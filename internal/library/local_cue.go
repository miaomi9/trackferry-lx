package library

import (
	"cmp"
	"context"
	"crypto/rand"
	"crypto/sha256"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"io/fs"
	"os"
	"path"
	"path/filepath"
	"reflect"
	"slices"
	"strconv"
	"strings"
	"sync"
	"time"

	"trackferry/internal/audio"
	"trackferry/internal/cue"
	"trackferry/internal/media"
	mediaflac "trackferry/internal/media/flac"
	"trackferry/internal/names"
	"trackferry/internal/store"
)

const maxFLACIndexCache = 16

type flacIndexEntry struct {
	idx *mediaflac.Index
	at  time.Time
}

type flacIndexCache struct {
	mu sync.Mutex
	m  map[string]*flacIndexEntry
}

func flacCacheKey(assetID string, size, modified int64) string {
	return fmt.Sprintf("%s/%d/%d", assetID, size, modified)
}

func (c *flacIndexCache) clear() {
	c.mu.Lock()
	clear(c.m)
	c.mu.Unlock()
}

func (c *flacIndexCache) dropAsset(assetID string) {
	if assetID == "" {
		return
	}
	prefix := assetID + "/"
	c.mu.Lock()
	for k := range c.m {
		if strings.HasPrefix(k, prefix) {
			delete(c.m, k)
		}
	}
	c.mu.Unlock()
}

func (c *flacIndexCache) get(id string) *mediaflac.Index {
	c.mu.Lock()
	defer c.mu.Unlock()
	if e := c.m[id]; e != nil {
		e.at = time.Now()
		return e.idx
	}
	return nil
}

func (c *flacIndexCache) put(id string, idx *mediaflac.Index) {
	if id == "" || idx == nil {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if c.m == nil {
		c.m = make(map[string]*flacIndexEntry, 4)
	}
	c.m[id] = &flacIndexEntry{idx: idx, at: time.Now()}
	for len(c.m) > maxFLACIndexCache {
		oldKey := ""
		for k, v := range c.m {
			if oldKey == "" || v.at.Before(c.m[oldKey].at) {
				oldKey = k
			}
		}
		delete(c.m, oldKey)
	}
}

func flacTagsOf(t store.TrackRow, albumArtist, date, genre string) mediaflac.Tags {
	return mediaflac.Tags{
		Title:       t.Title,
		Artist:      t.Artist,
		Album:       t.Album,
		AlbumArtist: albumArtist,
		Date:        date,
		Genre:       genre,
		TrackNo:     t.TrackNo,
		DiscNo:      t.DiscNo,
	}
}

func virtual(p string) bool { return strings.HasPrefix(p, "@cue/") || strings.Contains(p, "/@cue/") }
func displayPath(t store.TrackRow) string {
	if t.Cue == nil || t.Cue.Local == nil {
		return t.Path
	}
	return path.Join(path.Dir(t.Cue.Local.Path), fmt.Sprintf("%02d - %s.%s", t.TrackNo, strings.NewReplacer("/", "／", "\\", "＼", ":", "：").Replace(t.Title), t.Format))
}
func (l *Library) scopeLocal(t *store.TrackRow) {
	t.ListRoot = l.ListRoot()
	if name, inside, ok := strings.Cut(t.Path, "/"); ok {
		if dir, extra := l.extraDir(name); extra {
			t.ListRoot, t.ListRel = (ExtraFolder{Dir: dir}).scope(), inside
		}
	}
}

type cueScan struct {
	l              *Library
	ctx            context.Context
	scan           int64
	rep            *Report
	root           *RootReport
	top            string
	covers         *folderCovers
	known          map[string]store.TrackRow
	previous       map[string][]store.TrackRow
	reread         bool
	note           func(rel string, unreadable bool)
	skip           map[string]bool
	restore        []store.TrackRow
	unreadableDirs map[string]bool
}

func (s *cueScan) warn(name, reason string) {
	s.l.mu.Lock()
	defer s.l.mu.Unlock()
	s.rep.skip("CUE 未分轨 · "+reason+"，已保留整轨", name)
}
func (s *cueScan) markDirUnreadable(relDir string) {
	if s.unreadableDirs == nil {
		s.unreadableDirs = map[string]bool{}
	}
	s.unreadableDirs[relDir] = true
}
func (s *cueScan) markUnreadable(relDir, rel string) {
	s.markDirUnreadable(relDir)
	if s.note != nil {
		s.note(rel, true)
	}
}
func (s *cueScan) keepUnchangedOthers(root *os.Root, relDir string, names []string, files map[string]cue.File) bool {
	for _, other := range names {
		if _, inCue := files[other]; inCue {
			continue
		}
		p := path.Join(relDir, other)
		old, ok := s.known[p]
		if !ok {
			return false
		}
		fi, err := root.Stat(other)
		if err != nil || old.Size != fi.Size() || old.MTimeMS != fi.ModTime().UnixMilli() {
			return false
		}
	}
	return true
}

// unchangedMembers 核对整轨已有部分实体单曲时的快路径条件：
// 上一轮匹配的实体单曲必须仍在当前目录中且未变更，虚拟单曲集合也必须完全一致。
func (s *cueScan) unchangedMembers(rel, relDir string, names []string, files map[string]cue.File, prev []store.TrackRow, wantTracks int) bool {
	if len(prev) == wantTracks {
		return true
	}
	whole := store.TrackRow{Path: rel, Root: s.root.Name}
	s.l.scopeLocal(&whole)
	a, err := s.l.st.CueAsset(s.ctx, whole.ListRoot, rel, "")
	if err != nil || a.ID == "" || len(a.Members) != wantTracks {
		return false
	}
	others := make(map[string]bool, len(names))
	for _, other := range names {
		if _, inCue := files[other]; !inCue {
			others[path.Join(relDir, other)] = true
		}
	}
	prevPaths := make(map[string]bool, len(prev))
	for _, t := range prev {
		prevPaths[t.Path] = true
	}
	virtualCount := 0
	for _, m := range a.Members {
		if virtual(m) {
			if !prevPaths[m] {
				return false
			}
			virtualCount++
		} else if !others[m] {
			return false
		}
	}
	return virtualCount == len(prev)
}
func (s *cueScan) folder(dir string, entries []fs.DirEntry) error {
	if err := s.ctx.Err(); err != nil {
		return err
	}
	relDir, _ := filepath.Rel(s.top, dir)
	relDir = path.Join(s.root.Name, filepath.ToSlash(relDir))
	var allNames []string
	var names []string
	files := map[string]cue.File{}
	var sheets []string
	for _, d := range entries {
		if skip(d.Name()) || d.IsDir() {
			continue
		}
		if !d.Type().IsRegular() && d.Type()&fs.ModeSymlink == 0 {
			continue
		}
		allNames = append(allNames, d.Name())
		switch strings.ToLower(path.Ext(d.Name())) {
		case ".wav", ".flac":
			names = append(names, d.Name())
		case ".cue":
			sheets = append(sheets, d.Name())
		}
	}
	root, err := os.OpenRoot(dir)
	if err != nil {
		s.markUnreadable(relDir, relDir)
		return nil
	}
	defer root.Close()
	infos := map[string]fs.FileInfo{}
	for _, name := range sheets {
		if err := s.ctx.Err(); err != nil {
			return err
		}
		f, err := root.Open(name)
		if err != nil {
			s.markUnreadable(relDir, path.Join(relDir, name))
			continue
		}
		info, err := f.Stat()
		if err != nil {
			f.Close()
			s.markUnreadable(relDir, path.Join(relDir, name))
			continue
		}
		if !info.Mode().IsRegular() {
			f.Close()
			continue
		}
		infos[name] = info
		b, err := io.ReadAll(io.LimitReader(f, 4<<20))
		f.Close()
		if err != nil {
			s.markUnreadable(relDir, path.Join(relDir, name))
			continue
		}
		if info.Size() > 4<<20 {
			s.warn(name, "文件过大")
			continue
		}
		if int64(len(b)) != info.Size() {
			s.markUnreadable(relDir, path.Join(relDir, name))
			continue
		}
		groups := cue.Parse(b, names)
		if len(groups) == 0 {
			s.warn(name, "缺少 FILE")
		}
		for _, g := range groups {
			if exact := cue.ExactMatch(g.Name, allNames); exact != "" {
				ext := strings.ToLower(path.Ext(exact))
				if ext != ".wav" && ext != ".flac" {
					s.warn(exact, "暂不支持该格式分轨")
					continue
				}
			}
			p := cue.Resolve(g.Name, names)
			if p == "" {
				s.warn(name, "找不到唯一对应的 WAV 或 FLAC")
				continue
			}
			g.Name = p
			if prev, ok := files[p]; ok && !reflect.DeepEqual(prev, g) {
				g.Problem = "多份 CUE 内容冲突"
			}
			files[p] = g
		}
	}
	for _, name := range names {
		if err := s.ctx.Err(); err != nil {
			return err
		}
		g, ok := files[name]
		if !ok {
			continue
		}
		if g.Problem != "" {
			s.warn(name, g.Problem)
			continue
		}
		if len(g.Tracks) == 1 && g.Tracks[0].Frame == 0 {
			continue
		}
		rel := path.Join(relDir, name)
		raw, _ := json.Marshal(g)
		signature := fmt.Sprintf("%x", sha256.Sum256(raw))
		if prev := s.previous[rel]; !s.reread && len(prev) > 0 && len(prev) <= len(g.Tracks) && s.keepUnchangedOthers(root, relDir, names, files) && s.unchangedMembers(rel, relDir, names, files, prev, len(g.Tracks)) {
			loc := prev[0].Cue.Local
			fi, err := root.Stat(name)
			if err != nil {
				s.markUnreadable(relDir, rel)
				s.skipFile(rel)
				continue
			}
			folderCover := s.covers.of(rel)
			coverOK := prev[0].Cover == localCoverID(rel) || prev[0].Cover == folderCover || (folderCover == "" && strings.HasPrefix(prev[0].Cover, NetCover))
			if loc.Sheet == signature && loc.Size == fi.Size() && loc.Modified == fi.ModTime().UnixNano() && coverOK {
				var ids []int64
				for _, t := range prev {
					ids = append(ids, t.ID)
				}
				if err = s.l.st.SaveTracks(s.ctx, s.scan, nil, ids); err != nil {
					return err
				}
				s.record(rel, len(ids), 0, 0)
				continue
			}
		}
		f, err := root.Open(name)
		if err != nil {
			s.markUnreadable(relDir, rel)
			if len(s.previous[rel]) > 0 {
				s.skipFile(rel)
			}
			continue
		}
		fi, err := f.Stat()
		if err != nil || !fi.Mode().IsRegular() {
			f.Close()
			if err != nil {
				s.markUnreadable(relDir, rel)
				if len(s.previous[rel]) > 0 {
					s.skipFile(rel)
				}
			}
			continue
		}
		infos[name] = fi
		change, flacIdx, err := s.album(f, fi, rel, g, names, files)
		f.Close()
		if err != nil {
			var bad badAlbum
			if errors.As(err, &bad) {
				s.warn(name, bad.Error())
				continue
			}
			var ioErr readAlbumErr
			if errors.As(err, &ioErr) {
				s.markUnreadable(relDir, rel)
				if len(s.previous[rel]) > 0 {
					s.skipFile(rel)
				}
				continue
			}
			return err
		}
		changedMidScan := false
		for p, old := range infos {
			now, err := root.Stat(p)
			if err != nil || !os.SameFile(old, now) || old.Size() != now.Size() || !old.ModTime().Equal(now.ModTime()) {
				changedMidScan = true
				break
			}
		}
		if changedMidScan {
			s.markUnreadable(relDir, rel)
			if len(s.previous[rel]) > 0 {
				s.skipFile(rel)
			}
			continue
		}
		for _, r := range change.Rows {
			r.Cue.Local.Sheet = signature
		}
		if err = s.l.st.PublishCue(s.ctx, s.scan, change); err != nil {
			return err
		}
		if flacIdx != nil && change.Asset != nil {
			s.l.flacCache.put(flacCacheKey(change.Asset.ID, change.Asset.Size, change.Asset.Modified), flacIdx)
		}
		s.record(rel, len(change.Rows), len(change.Rows), len(change.Drop))
	}
	return nil
}
func (s *cueScan) skipFile(rel string) {
	if s.skip == nil {
		s.skip = map[string]bool{}
	}
	s.skip[rel] = true
}
func (s *cueScan) record(rel string, n, added, dropped int) {
	s.skipFile(rel)
	s.l.mu.Lock()
	s.root.Tracks += n
	s.l.seen++
	s.rep.Added += added
	s.rep.Removed += int64(dropped)
	s.l.mu.Unlock()
}

type badAlbum struct{ error }
type readAlbumErr struct{ error }

func invalidAlbum(err error) error {
	if errors.Is(err, context.Canceled) || errors.Is(err, context.DeadlineExceeded) {
		return err
	}
	var pe *os.PathError
	if errors.As(err, &pe) {
		return readAlbumErr{err}
	}
	return badAlbum{err}
}

// A WAV signature excludes tags and padding. Only probe small PCM windows.
func wavKey(f *os.File, w *media.WAV) (string, error) {
	h := sha256.New()
	fmt.Fprintf(h, "%x/%d", w.Format, w.Samples)
	n := w.Align * w.Samples
	block := min(n, 32768)
	for _, start := range []int64{0, (n - block) / 2, n - block} {
		if _, err := io.CopyN(h, io.NewSectionReader(f, w.Data+start, block), block); err != nil {
			return "", err
		}
	}
	return fmt.Sprintf("%x", h.Sum(nil)), nil
}

func (s *cueScan) album(f *os.File, fi fs.FileInfo, rel string, g cue.File, names []string, groups map[string]cue.File) (store.CueChange, *mediaflac.Index, error) {
	var c store.CueChange
	whole := store.TrackRow{Path: rel, Root: s.root.Name}
	s.l.scopeLocal(&whole)
	a, err := s.l.st.CueAsset(s.ctx, whole.ListRoot, rel, "")
	if err != nil {
		return c, nil, err
	}
	ext := strings.ToLower(path.Ext(rel))
	var w *media.WAV
	var flacIdx *mediaflac.Index
	var rate, bits int
	var total int64
	var key string
	var starts []int64

	switch ext {
	case ".wav":
		w, err = media.ReadWAV(f, fi.Size())
		if err != nil {
			return c, nil, invalidAlbum(err)
		}
		rate, bits, total = w.Rate, w.Bits, w.Samples
		starts, err = g.Starts(rate, total)
		if err != nil {
			return c, nil, badAlbum{err}
		}
		key, err = wavKey(f, w)
		if err != nil {
			return c, nil, invalidAlbum(err)
		}
	case ".flac":
		info, audioStart, err := mediaflac.ReadInfo(f, fi.Size())
		if err != nil {
			return c, nil, invalidAlbum(err)
		}
		// 头文件已有总采样数时，先验 CUE 时间点，明显不匹配（如 4 分半配 37 分钟）立即拒绝，不扫整碟。
		if info.TotalSamples > 0 {
			if _, err = g.Starts(info.SampleRate, info.TotalSamples); err != nil {
				return c, nil, badAlbum{err}
			}
		}
		// 若文件未变且已有持久化帧索引（含同目录改 CUE 或带 MD5 的整体挪动目录），直接复用。
		if a.ID == "" && info.HasMD5() && info.TotalSamples > 0 {
			h := sha256.New()
			fmt.Fprintf(h, "flac-md5/%d/%d/%d/%d/%x", info.SampleRate, info.Channels, info.BitsPerSample, info.TotalSamples, info.MD5)
			md5Key := fmt.Sprintf("%x", h.Sum(nil))
			moved, err := s.l.st.CueAsset(s.ctx, whole.ListRoot, "", md5Key)
			if err != nil {
				return c, nil, err
			}
			if moved.ID != "" {
				if _, err = os.Stat(s.l.File(moved.Path)); errors.Is(err, fs.ErrNotExist) {
					a = moved
				}
			}
		}
		if a.ID != "" && a.Size == fi.Size() && a.Modified == fi.ModTime().UnixNano() {
			cacheKey := flacCacheKey(a.ID, a.Size, a.Modified)
			if cached := s.l.flacCache.get(cacheKey); cached != nil && cached.AudioStart == audioStart && cached.Info == info {
				flacIdx = cached
			} else if raw, gotSize, gotMod, err := s.l.st.CueFrames(s.ctx, a.ID); err == nil && len(raw) > 0 && gotSize == a.Size && gotMod == a.Modified {
				if parsed, uerr := mediaflac.UnmarshalIndex(raw); uerr == nil && parsed.AudioStart == audioStart && parsed.Info == info {
					flacIdx = parsed
				}
			}
		}
		if flacIdx == nil {
			flacIdx, err = mediaflac.BuildIndex(s.ctx, f, fi.Size())
			if err != nil {
				return c, nil, invalidAlbum(err)
			}
			c.Frames = flacIdx.Marshal()
		}
		rate, bits, total = flacIdx.Info.SampleRate, flacIdx.Info.BitsPerSample, flacIdx.TotalSamples
		starts, err = g.Starts(rate, total)
		if err != nil {
			return c, nil, badAlbum{err}
		}
		key, err = flacIdx.Fingerprint(f)
		if err != nil {
			return c, nil, invalidAlbum(err)
		}
	default:
		return c, nil, badAlbum{errors.New("暂不支持该编码")}
	}

	if a.ID == "" {
		moved, err := s.l.st.CueAsset(s.ctx, whole.ListRoot, "", key)
		if err != nil {
			return c, nil, err
		}
		if moved.ID != "" {
			if _, err = os.Stat(s.l.File(moved.Path)); errors.Is(err, fs.ErrNotExist) {
				a = moved
			}
		}
		if a.ID == "" {
			var id [16]byte
			rand.Read(id[:])
			a.ID = fmt.Sprintf("%x", id)
		}
	}
	old := s.previous[a.Path]
	prior := s.known[rel]
	_, _ = f.Seek(0, io.SeekStart)
	meta, _ := audio.ReadMeta(f, ext, fi.Size())
	album := cmp.Or(g.Album, meta.Album, path.Base(path.Dir(rel)))
	if album == "." {
		album = ""
	}
	albumArtist := cmp.Or(g.Artist, meta.AlbumArtist)
	cover := s.covers.cover(whole, meta.Picture)
	parent := ""
	if whole.ListRel != "" {
		parent = s.root.Name
	}
	c.Replace = map[string][]store.TrackRow{}
	var members []store.TrackRow
	used := map[string]bool{}
	oldStarts := a.Starts
	if len(oldStarts) > len(a.Members) {
		oldStarts = oldStarts[:len(a.Members)]
	}
	newStarts := starts[:len(g.Tracks)]
	basePaths := make([]string, len(g.Tracks))
	baseSet := make(map[string]bool, len(g.Tracks))
	for i := range g.Tracks {
		bp := path.Join(parent, "@cue", a.ID, fmt.Sprintf("%d%s", starts[i], ext))
		basePaths[i] = bp
		baseSet[bp] = true
	}
	picked := make(map[string]bool, len(g.Tracks))
	for i, tr := range g.Tracks {
		start, end := starts[i], starts[i+1]
		p := basePaths[i]
		// Keep a corrected cut's identity when the same ordinal is unambiguous.
		// 若旧路径恰好等于某首新曲的真实起点路径，优先让起点等于该路径的那首使用，避免同一张专辑里路径重复覆盖。
		if len(a.Members) == len(g.Tracks) && len(oldStarts) == len(g.Tracks) && virtual(a.Members[i]) && !slices.Contains(oldStarts, start) && !slices.Contains(newStarts, oldStarts[i]) {
			if cand := a.Members[i]; !baseSet[cand] && !picked[cand] {
				p = cand
			}
		}
		picked[p] = true
		title := cmp.Or(tr.Title, fmt.Sprintf("第 %02d 轨", tr.No))
		artist := cmp.Or(tr.Artist, g.Artist, meta.Artist)
		t := store.TrackRow{Path: p, Root: whole.Root, Format: formats[ext], Title: title, Artist: artist, Album: album, TrackNo: tr.No, DiscNo: cmp.Or(g.Disc, meta.DiscNo), Tagged: tr.Title != "", Cover: cover, SampleRate: rate, Bits: bits, DurationMS: ((end-start)*1000 + int64(rate)/2) / int64(rate), MTimeMS: fi.ModTime().UnixMilli(), AddedMS: min(fi.ModTime().UnixMilli(), time.Now().UnixMilli())}
		t.AlbumID = localAlbumID(t.Root, rel, album, albumArtist)
		if single, ok := s.single(t, rel, names, groups, used); ok {
			used[single.Path] = true
			members = append(members, single)
			continue
		}
		before := s.known[p]
		if before.ID == 0 {
			before = prior
		}
		if before.ID > 0 {
			t.Favorite = before.Favorite
			t.AddedMS = before.AddedMS
			if t.Cover == "" && strings.HasPrefix(before.Cover, NetCover) {
				t.Cover = before.Cover
			}
		}
		local := &media.Local{Path: rel, Size: fi.Size(), Modified: fi.ModTime().UnixNano(), Start: start, End: end}
		var codecTag string
		if w != nil {
			local.WAV = w
			_, t.Size = w.Slice(f, start, end)
			codecTag = "wav1"
		} else {
			local.FLAC = &media.FLACTags{AlbumArtist: albumArtist, Date: g.Date, Genre: g.Genre}
			trView, err := mediaflac.OpenTrack(f, flacIdx, start, end, flacTagsOf(t, albumArtist, g.Date, g.Genre))
			if err != nil {
				return c, nil, invalidAlbum(err)
			}
			t.Size = trView.Size()
			codecTag = "flac1"
		}
		version, _ := json.Marshal([]any{codecTag, key, local.Modified, start, end, t.Title, t.Artist, t.Album, albumArtist, t.TrackNo, t.DiscNo, g.Date, g.Genre})
		t.Cue = &media.Cue{Local: local, CacheID: a.ID, Version: fmt.Sprintf("%x", sha256.Sum256(version))}
		s.l.scopeLocal(&t)
		members = append(members, t)
		c.Rows = append(c.Rows, t)
		used[p] = true
	}
	if prior.ID > 0 {
		if members[0].Cue != nil && s.known[members[0].Path].ID == 0 {
			c.From, c.To = rel, members[0].Path
		} else {
			c.Drop = append(c.Drop, prior.ID)
		}
	}
	c.Replace[whole.ListPath()] = members
	for _, t := range old {
		if !used[t.Path] {
			c.Drop = append(c.Drop, t.ID)
			var target []store.TrackRow
			if len(a.Members) == len(members) {
				if idx := slices.Index(a.Members, t.Path); idx >= 0 {
					target = members[idx : idx+1]
				}
			}
			if target == nil {
				target = cueTrackAt(starts, members, cueOldStart(t))
			}
			c.Replace[t.ListPath()] = target
		}
	}
	a.Path, a.Scope, a.Size, a.Modified, a.Fingerprint = rel, whole.ListRoot, fi.Size(), fi.ModTime().UnixNano(), key
	a.Starts = starts
	a.Members = nil
	for _, t := range members {
		a.Members = append(a.Members, t.Path)
	}
	c.Asset = &a
	return c, flacIdx, nil
}

// Prefer an existing single only for a unique title and compatible recording.
func (s *cueScan) single(t store.TrackRow, rel string, candidates []string, groups map[string]cue.File, used map[string]bool) (store.TrackRow, bool) {
	var match store.TrackRow
	if !t.Tagged {
		return match, false
	}
	for _, name := range candidates {
		if _, album := groups[name]; album {
			continue
		}
		p := path.Join(path.Dir(rel), name)
		if used[p] {
			continue
		}
		r := s.known[p]
		if r.ID == 0 {
			m, err := audio.ReadFile(s.l.File(p), strings.ToLower(path.Ext(p)))
			if err != nil {
				continue
			}
			title, artist := audio.FromName(p)
			r = store.TrackRow{Path: p, Title: cmp.Or(m.Title, title), Artist: cmp.Or(m.Artist, artist), Album: m.Album, TrackNo: m.TrackNo, DurationMS: m.Duration.Milliseconds()}
			s.l.scopeLocal(&r)
		}
		if names.Norm(t.Title) != names.Norm(r.Title) || r.TrackNo > 0 && r.TrackNo != t.TrackNo || r.Artist != "" && t.Artist != "" && names.Norm(r.Artist) != names.Norm(t.Artist) || r.DurationMS <= 0 || r.DurationMS-t.DurationMS >= 2000 || t.DurationMS-r.DurationMS >= 2000 {
			continue
		}
		if match.Path != "" {
			return store.TrackRow{}, false
		}
		match = r
	}
	return match, match.Path != ""
}
func cueOldStart(t store.TrackRow) int64 {
	if t.Cue != nil && t.Cue.Local != nil {
		return t.Cue.Local.Start
	}
	base := strings.TrimSuffix(path.Base(t.Path), path.Ext(t.Path))
	n, _ := strconv.ParseInt(base, 10, 64)
	return n
}

// cueTrackAt 返回新切法中包含旧起点的那一首；越界时就近指到首首或末首。
func cueTrackAt(starts []int64, members []store.TrackRow, start int64) []store.TrackRow {
	if len(members) == 0 {
		return nil
	}
	for i := range members {
		if starts[i] <= start && start < starts[i+1] {
			return members[i : i+1]
		}
	}
	if start >= starts[len(members)] {
		return members[len(members)-1:]
	}
	return members[:1]
}

func (s *cueScan) finish() error {
	for _, t := range s.restore {
		if s.unreadableDirs[path.Dir(t.Path)] {
			continue
		}
		rows := s.previous[t.Path]
		slices.SortFunc(rows, func(a, b store.TrackRow) int { return cmp.Compare(a.Cue.Local.Start, b.Cue.Local.Start) })
		s.l.scopeLocal(&t)
		c := store.CueChange{From: rows[0].Path, To: t.Path, Replace: map[string][]store.TrackRow{}}
		for i, r := range rows {
			if i > 0 {
				c.Drop = append(c.Drop, r.ID)
			}
			t.Favorite = t.Favorite || r.Favorite
			c.Replace[r.ListPath()] = []store.TrackRow{t}
		}
		c.Rows = []store.TrackRow{t}
		if err := s.l.st.PublishCue(s.ctx, s.scan, c); err != nil {
			return err
		}
	}
	return nil
}

func (l *Library) loadFLACIndex(ctx context.Context, assetID string, size, modified int64) (*mediaflac.Index, error) {
	return l.loadFLACIndexWith(ctx, assetID, size, modified, l.st.CueFrames)
}

func (l *Library) loadFLACIndexWith(ctx context.Context, assetID string, size, modified int64, read func(context.Context, string) ([]byte, int64, int64, error)) (*mediaflac.Index, error) {
	key := flacCacheKey(assetID, size, modified)
	if idx := l.flacCache.get(key); idx != nil {
		return idx, nil
	}
	raw, gotSize, gotMod, err := read(ctx, assetID)
	if err != nil {
		return nil, err
	}
	if gotSize != size || gotMod != modified {
		return nil, errors.New("整轨已变更，请重新扫描")
	}
	idx, err := mediaflac.UnmarshalIndex(raw)
	if err != nil {
		return nil, err
	}
	l.flacCache.put(key, idx)
	return idx, nil
}

// pruneCueAssets 在对应作用域已完整读完后，清理确认已从磁盘消失的整轨资产及其帧索引。
func (l *Library) pruneCueAssets(ctx context.Context, completeScopes map[string]bool) error {
	if len(completeScopes) == 0 {
		return nil
	}
	albums, err := l.st.CueAlbums(ctx)
	if err != nil || len(albums) == 0 {
		return err
	}
	var drop []string
	for _, a := range albums {
		if !completeScopes[a.Scope] {
			continue
		}
		if _, err := os.Stat(l.File(a.Path)); errors.Is(err, fs.ErrNotExist) {
			drop = append(drop, a.ID)
		}
	}
	if len(drop) == 0 {
		return nil
	}
	if err := l.st.DropCueAssets(ctx, drop); err != nil {
		return err
	}
	for _, id := range drop {
		l.flacCache.dropAsset(id)
	}
	return nil
}

func (l *Library) openLocalFile(ctx context.Context, t store.TrackRow) (*os.File, error) {
	loc := t.Cue.Local
	if err := ctx.Err(); err != nil {
		return nil, err
	}
	if cur, ok := l.cueAt(t.Path); !ok || cur.Cue.Version != t.Cue.Version {
		return nil, os.ErrNotExist
	}
	file := l.File(loc.Path)
	root, err := os.OpenRoot(filepath.Dir(file))
	if err != nil {
		return nil, err
	}
	defer root.Close()
	f, err := root.Open(filepath.Base(file))
	if err != nil {
		return nil, err
	}
	fi, err := f.Stat()
	if err != nil || fi.Size() != loc.Size || fi.ModTime().UnixNano() != loc.Modified {
		f.Close()
		return nil, errors.New("整轨已变更，请重新扫描")
	}
	return f, nil
}

func (l *Library) openLocalFLACTrack(ctx context.Context, t store.TrackRow) (*mediaflac.Track, *os.File, error) {
	loc := t.Cue.Local
	if loc == nil || loc.FLAC == nil {
		return nil, nil, errors.New("不是 FLAC 分轨")
	}
	idx, err := l.loadFLACIndex(ctx, t.Cue.CacheID, loc.Size, loc.Modified)
	if err != nil {
		return nil, nil, err
	}
	f, err := l.openLocalFile(ctx, t)
	if err != nil {
		return nil, nil, err
	}
	tr, err := mediaflac.OpenTrack(f, idx, loc.Start, loc.End, flacTagsOf(t, loc.FLAC.AlbumArtist, loc.FLAC.Date, loc.FLAC.Genre))
	if err != nil || tr.Size() != t.Size {
		f.Close()
		if err == nil {
			err = errors.New("分轨长度已变更")
		}
		return nil, nil, err
	}
	return tr, f, nil
}

func (l *Library) localFLACLayout(ctx context.Context, t store.TrackRow) (*media.FLACLayout, error) {
	tr, f, err := l.openLocalFLACTrack(ctx, t)
	if err != nil {
		return nil, err
	}
	defer f.Close()
	layout := tr.Layout()
	return &media.FLACLayout{
		StreamInfo: layout.StreamInfo,
		AudioStart: layout.AudioStart,
		Sizes:      layout.Sizes,
		Samples:    layout.Samples,
	}, nil
}

func (l *Library) openLocalCue(ctx context.Context, t store.TrackRow) (media.Reader, error) {
	loc := t.Cue.Local
	if loc.FLAC != nil {
		tr, f, err := l.openLocalFLACTrack(ctx, t)
		if err != nil {
			return nil, err
		}
		return struct {
			io.ReaderAt
			io.Closer
		}{tr, f}, nil
	}
	if loc.WAV == nil {
		return nil, errors.New("不支持的本地分轨类型")
	}
	f, err := l.openLocalFile(ctx, t)
	if err != nil {
		return nil, err
	}
	r, n := loc.WAV.Slice(f, loc.Start, loc.End)
	if n != t.Size {
		f.Close()
		return nil, errors.New("分轨长度已变更")
	}
	return struct {
		io.ReaderAt
		io.Closer
	}{r, f}, nil
}

func (x *index) cueAliases(ctx context.Context, st *store.Store) error {
	albums, err := st.CueAlbums(ctx)
	if err != nil {
		return err
	}
	for _, a := range albums {
		if _, whole := x.byPath[a.Path]; whole {
			continue
		}
		scope := x.listRoot
		if top, _, ok := strings.Cut(a.Path, "/"); ok && x.extraScopes[top] != "" {
			scope = x.extraScopes[top]
		}
		if scope != a.Scope {
			continue
		}
		var ids []int
		for _, p := range a.Members {
			if i, ok := x.byPath[p]; ok {
				ids = append(ids, i)
			}
		}
		if len(ids) == len(a.Members) && len(ids) > 0 {
			if x.cuePaths == nil {
				x.cuePaths = map[string][]int{}
			}
			x.cuePaths[a.Path] = ids
		}
	}
	return nil
}
