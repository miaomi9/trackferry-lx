package library

import (
	"context"
	"crypto/sha256"
	"encoding/json"
	"errors"
	"fmt"
	"strings"
	"time"

	"trackferry/internal/feiniu"
	"trackferry/internal/media"
	"trackferry/internal/store"
)

// Only verified tracks enter the index. The first scan after startup also
// picks up work interrupted before publication, without a second database.
type CueCache interface {
	Scope() string
	NeedsCheck(*media.Cue) bool
	Verify(context.Context, string, media.CueSource) (*media.Cue, int64, feiniu.CueResult, error)
	Open(context.Context, string, *media.Cue, int64) (media.Reader, error)
}

// Older clients display unfamiliar reasons verbatim.
const (
	cueNoDuration  = "CUE 分轨缺少有效时长，请在飞牛重新扫描"
	cueBadStart    = "CUE 分轨起点无效，请核对整轨文件"
	cueBadLength   = "CUE 分轨时长不符，请核对整轨文件"
	cueUnavailable = "飞牛未能提供完整的 CUE 单曲，下次同步重试"
)

// Include the same listing fields as a verified cache hit. A repair, a new
// import or a different account must not inherit the earlier failure.
func cueFingerprint(t store.TrackRow) string {
	raw, _ := json.Marshal([]any{t.GUID, t.Cue.Source, t.FilePath, t.AddedMS})
	return fmt.Sprintf("%x", sha256.Sum256(raw))
}

type cueBatch struct {
	scanID       int64
	generation   uint64
	report, part *Report
	tracks       []store.TrackRow
}

func (r *Report) skip(why, name string) {
	r.Skipped++
	if r.SkippedBy == nil {
		r.SkippedBy, r.SkippedSome = map[string]int{}, map[string][]string{}
	}
	r.SkippedBy[why]++
	if len(r.SkippedSome[why]) < 3 {
		r.SkippedSome[why] = append(r.SkippedSome[why], name)
	}
}

func (l *Library) runCues(ctx context.Context) {
	for {
		select {
		case <-ctx.Done():
			return
		case batch := <-l.cueJobs:
			if err := l.verifyCues(ctx, batch); err != nil && ctx.Err() == nil {
				l.log.Warn("曲库　飞牛分轨验证中断，下一次同步继续", "原因", err)
			}
		}
	}
}

type cueCheck struct {
	track store.TrackRow
	why   string
}

// Never hold a scan, index or database lock while waiting for the NAS.
// Publish the first result promptly, then batch index rebuilds for large libraries.
func (l *Library) verifyCues(ctx context.Context, b *cueBatch) error {
	var checks []cueCheck
	var last time.Time
	for i, t := range b.tracks {
		if ctx.Err() != nil || l.cueGeneration.Load() != b.generation {
			return ctx.Err()
		}
		if l.CueCache.Scope() != t.Cue.Source.Scope {
			return feiniu.ErrNotLinked
		}
		cue, size, got, err := l.CueCache.Verify(ctx, t.GUID, t.Cue.Source)
		why := ""
		switch {
		case ctx.Err() != nil:
			return ctx.Err()
		case errors.Is(err, feiniu.ErrCueStart):
			why = cueBadStart
		case errors.Is(err, feiniu.ErrCueLength):
			why = cueBadLength
		case err != nil:
			why = cueUnavailable
		default:
			t.Cue, t.Size, t.DurationMS, t.SampleRate = cue, size, got.Duration.Round(time.Millisecond).Milliseconds(), got.SampleRate
		}
		checks = append(checks, cueCheck{t, why})
		if i == 0 || i == len(b.tracks)-1 || len(checks) >= 256 || time.Since(last) >= 5*time.Minute {
			if err := l.publishCues(ctx, b, checks); err != nil {
				return err
			}
			checks = checks[:0]
			last = time.Now()
		}
	}
	return nil
}

func (l *Library) publishCues(ctx context.Context, b *cueBatch, checks []cueCheck) error {
	l.scanMu.Lock()
	defer l.scanMu.Unlock()
	if l.cueGeneration.Load() != b.generation || b.tracks[0].Cue.Source.Scope != l.CueCache.Scope() {
		return nil
	}
	var good []store.TrackRow
	var gone []int64
	rejected := map[string]string{}
	for _, c := range checks {
		if c.why == "" {
			good = append(good, c.track)
		} else if c.why != cueUnavailable {
			rejected[cueFingerprint(c.track)] = c.why
			if c.track.ID != 0 {
				gone = append(gone, c.track.ID)
			}
		}
	}
	if len(good) > 0 {
		if err := l.st.SaveTracks(ctx, b.scanID, good, nil); err != nil {
			return err
		}
	}
	if len(gone) > 0 {
		if err := l.st.DropTracks(ctx, gone); err != nil {
			return err
		}
	}
	if err := l.st.UpdateCueRejections(ctx, rejected, nil); err != nil {
		return err
	}
	if len(good) > 0 || len(gone) > 0 {
		if err := l.Load(ctx); err != nil {
			l.mu.Lock()
			l.loaded = false
			l.mu.Unlock()
			return err
		}
	}
	l.mu.Lock()
	update := func(rep *Report) {
		rep.CuePending -= len(checks)
		rep.Added += len(good)
		rep.Removed += int64(len(gone))
		for _, c := range checks {
			if c.why != "" {
				rep.skip(c.why, c.track.Title)
			}
		}
	}
	update(b.part)
	if b.report != b.part {
		update(b.report)
	}
	for _, t := range good {
		for i := range b.part.Roots {
			if b.part.Roots[i].Name == t.Root {
				b.part.Roots[i].Tracks++
				break
			}
		}
	}
	raw, err := json.Marshal(b.report)
	l.mu.Unlock()
	if err != nil {
		return err
	}
	state := "done"
	if b.report.Error != "" {
		state = "failed"
	}
	return l.st.FinishScan(ctx, b.scanID, state, string(raw), time.UnixMilli(b.report.FinishedMS))
}

// Look up the actual copy, including a secondary Feiniu copy. ByPath
// deliberately returns the displayed twin, which may be a different file.
func (l *Library) cueAt(rel string) (store.TrackRow, bool) {
	if !strings.HasPrefix(rel, RemotePrefix) {
		return store.TrackRow{}, false
	}
	x := l.index()
	i, ok := x.byPath[rel]
	if !ok {
		return store.TrackRow{}, false
	}
	t := x.rows[i]
	if t.Path == rel {
		return t, t.Cue != nil
	}
	for _, other := range x.twins[t.ID] {
		if other.Path == rel {
			return other, other.Cue != nil
		}
	}
	return store.TrackRow{}, false
}

func (l *Library) IsCue(guid string) bool {
	_, ok := l.cueAt(RemotePrefix + guid)
	return ok
}

func (l *Library) Media(rel string) *media.Representation {
	t, ok := l.cueAt(rel)
	if !ok {
		return nil
	}
	m := &media.Representation{Format: t.Format, Size: t.Size, Duration: time.Duration(t.DurationMS) * time.Millisecond, Version: t.Cue.Version}
	if srv := l.ServerOf(rel); srv == nil || !srv.Ready() || l.CueCache == nil || l.CueCache.NeedsCheck(t.Cue) || l.CueCache.Scope() != t.Cue.Source.Scope {
		m.Size = 0
	}
	m.Open = func(ctx context.Context) (media.Reader, error) {
		if l.CueCache == nil || m.Size == 0 {
			return nil, feiniu.ErrCueChanged
		}
		return l.CueCache.Open(ctx, t.GUID, t.Cue, t.Size)
	}
	return m
}
