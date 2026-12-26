package library

import (
	"context"
	"errors"
	"slices"
	"testing"
	"time"

	"trackferry/internal/feiniu"
	"trackferry/internal/media"
)

type fakeCueCache struct {
	CueCache
	verified int
	failures map[string]error
	onVerify func(int)
}

func (f *fakeCueCache) Scope() string              { return "test" }
func (f *fakeCueCache) NeedsCheck(*media.Cue) bool { return false }
func (f *fakeCueCache) Verify(ctx context.Context, guid string, src media.CueSource) (*media.Cue, int64, feiniu.CueResult, error) {
	f.verified++
	if f.onVerify != nil {
		f.onVerify(f.verified)
	}
	return &media.Cue{Source: src, CacheID: guid, Version: guid + "-audio", MissingMS: 960}, 120000, feiniu.CueResult{SampleRate: 48000, Duration: 3 * time.Second}, f.failures[guid]
}

func TestCueSyncAndReopen(t *testing.T) {
	ctx := t.Context()
	l, dir := newLib(t, nil)
	songs := []feiniu.Song{song(1, "月光", "甲", "a.flac"), song(2, "山谷", "甲", "a.flac"), song(3, "星空", "甲", "a.flac"), song(4, "海洋", "甲", "a.flac"), song(5, "晨雾", "甲", "b.mp3")}
	for i := range songs[:4] {
		s := &songs[i]
		s.Cue = true
		s.Duration = 3960
		s.Audio.Size = 999999
		s.Audio.SampleRate = 48000
		s.TrackNo = i + 1
	}
	f := &fakeRemote{linked: true, songs: songs, total: len(songs)}
	cache := &fakeCueCache{failures: map[string]error{"g3": feiniu.ErrCueStart, "g4": feiniu.ErrCueLength}}
	l.CueCache = cache
	l.Servers = []Server{Feiniu{f}}
	if err := l.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	before := l.Status()
	if before.Tracks != 1 || before.Last.CuePending != 4 || cache.verified != 0 {
		t.Fatal(before)
	}
	if err := l.verifyCues(ctx, <-l.cueJobs); err != nil {
		t.Fatal(err)
	}
	rep := l.Status().Last
	if before.Last.CuePending != 4 || rep.CuePending != 0 || rep.Added != 3 || rep.SkippedBy[cueBadStart] != 1 || rep.SkippedBy[cueBadLength] != 1 || l.Size() != 3 {
		t.Fatal(rep)
	}
	a, _ := l.ByPath("fn:g1")
	b, ok := l.ByPath("fn:g2")
	if !ok || b.ID == a.ID || b.Size != 120000 || b.DurationMS != 3000 || b.Format != "mp3" || b.TrackNo != 2 || b.Cue.MissingMS != 960 || b.Cue.Source.Size != 999999 {
		t.Fatal(a, b)
	}
	if res := l.Song("山谷", "甲", "山谷"); len(res.Matches) == 0 || res.Matches[0].ID != b.ID {
		t.Fatal(res)
	}
	if _, _, matched := l.AwaitImportedTrack(ctx, "山谷", "甲", "new.mp3", []string{KindFeiniu}, time.Nanosecond); matched {
		t.Fatal("matched an existing CUE as a new import")
	}
	reopened := New(dir, l.st, l.log)
	reopened.Servers = l.Servers
	reopened.CueCache = cache
	if err := reopened.Load(ctx); err != nil {
		t.Fatal(err)
	}
	if m := reopened.Media(b.Path); m == nil || m.Size != b.Size || m.Version != b.Cue.Version {
		t.Fatal(m)
	}
	if err := reopened.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	if r := reopened.Status().Last; r.Added != 0 || r.CuePending != 0 || r.SkippedBy[cueBadStart] != 1 || r.SkippedBy[cueBadLength] != 1 {
		t.Fatal(r)
	}
	// Bad declarations survive restart without a new transcode. A changed
	// source is checked again even when the GUID is unchanged.
	f.songs[2].Audio.Size++
	delete(cache.failures, "g3")
	if err := reopened.Scan(ctx); err != nil || reopened.Status().Last.CuePending != 1 {
		t.Fatal(err, reopened.Status().Last)
	}
	if err := reopened.verifyCues(ctx, <-reopened.cueJobs); err != nil {
		t.Fatal(err)
	}
	if cache.verified != 5 || reopened.Size() != 4 {
		t.Fatal(cache.verified, reopened.Size())
	}
	// A fresh declaration is verified before replacing the previous result.
	f.songs[1].Duration = 5000
	cache.failures["g2"] = errors.New("offline")
	if err := reopened.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	if err := reopened.verifyCues(ctx, <-reopened.cueJobs); err != nil {
		t.Fatal(err)
	}
	if got, ok := reopened.ByPath(b.Path); !ok || got.ID != b.ID || got.DurationMS != b.DurationMS {
		t.Fatal(got)
	}
	cache.failures["g2"] = feiniu.ErrCueLength
	if err := reopened.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	if err := reopened.verifyCues(ctx, <-reopened.cueJobs); err != nil {
		t.Fatal(err)
	}
	if _, ok := reopened.ByPath(b.Path); ok {
		t.Fatal("known truncated song remained playable")
	}
}

func TestCueSupersededScanCannotPublish(t *testing.T) {
	l, _ := newLib(t, nil)
	s := song(1, "山谷", "甲", "a.flac")
	s.Cue, s.Duration = true, 5000
	f := &fakeRemote{linked: true, songs: []feiniu.Song{s}, total: 1}
	l.Servers = []Server{Feiniu{f}}
	l.CueCache = &fakeCueCache{}
	if err := l.Scan(t.Context()); err != nil {
		t.Fatal(err)
	}
	old := <-l.cueJobs
	f.songs = nil
	f.total = 0
	if err := l.Scan(t.Context()); err != nil {
		t.Fatal(err)
	}
	if err := l.verifyCues(t.Context(), old); err != nil || l.Size() != 0 {
		t.Fatal(err, l.Size())
	}
}

func TestCuePublishBatches(t *testing.T) {
	l, _ := newLib(t, nil)
	songs := makeSongs(260)
	for i := range songs {
		songs[i].Cue, songs[i].Duration = true, 3960
	}
	l.Servers = []Server{Feiniu{&fakeRemote{linked: true, songs: songs, total: len(songs)}}}
	l.CueCache = &fakeCueCache{}
	if err := l.Scan(t.Context()); err != nil {
		t.Fatal(err)
	}
	var published []int
	l.SetLoadHook(func(context.Context) { published = append(published, l.Size()) })
	if err := l.verifyCues(t.Context(), <-l.cueJobs); err != nil {
		t.Fatal(err)
	}
	if !slices.Equal(published, []int{1, 257, 260}) || l.Status().Last.CuePending != 0 {
		t.Fatal(published, l.Status().Last)
	}
}

func TestCueRescanWhileBatchPending(t *testing.T) {
	l, _ := newLib(t, nil)
	songs := makeSongs(3)
	for i := range songs {
		songs[i].Cue, songs[i].Duration = true, 3960
	}
	l.Servers = []Server{Feiniu{&fakeRemote{linked: true, songs: songs, total: len(songs)}}}
	ctx, cancel := context.WithTimeout(t.Context(), 5*time.Second)
	defer cancel()
	entered, resume := make(chan struct{}), make(chan struct{})
	cache := &fakeCueCache{onVerify: func(n int) {
		if n == 3 {
			close(entered)
			select {
			case <-resume:
			case <-ctx.Done():
			}
		}
	}}
	l.CueCache = cache
	if err := l.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	done := make(chan struct{})
	go func() { defer close(done); l.runCues(ctx) }()
	defer func() { cancel(); <-done }()
	select {
	case <-entered:
	case <-ctx.Done():
		t.Fatal(ctx.Err())
	}
	songs[1].Title = "更新的歌名"
	songs[2].Audio.Size++
	if err := l.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	close(resume)
	for l.Status().Last.CuePending > 0 && ctx.Err() == nil {
		time.Sleep(time.Millisecond)
	}
	cancel()
	<-done
	row, ok := l.ByPath("fn:g1")
	if !ok || row.Title != songs[1].Title || l.Size() != 3 || cache.verified != 4 {
		t.Fatal(row, l.Size(), cache.verified)
	}
}
