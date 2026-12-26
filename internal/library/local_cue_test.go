package library

import (
	"bytes"
	"context"
	"encoding/binary"
	"fmt"
	"io"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"trackferry/internal/store"
)

const sheet = "TITLE 午夜\nPERFORMER 星辰\nFILE disc.flac WAVE\nTRACK 01 AUDIO\nTITLE 日出\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nTITLE 月落\nINDEX 00 00:00:71\nINDEX 01 00:01:00\n"

func wave(seconds int) []byte {
	b := make([]byte, 44+seconds*16000)
	copy(b, "RIFF")
	le := binary.LittleEndian
	le.PutUint32(b[4:], uint32(len(b)-8))
	copy(b[8:], "WAVEfmt ")
	le.PutUint32(b[16:], 16)
	le.PutUint16(b[20:], 1)
	le.PutUint16(b[22:], 1)
	le.PutUint32(b[24:], 8000)
	le.PutUint32(b[28:], 16000)
	le.PutUint16(b[32:], 2)
	le.PutUint16(b[34:], 16)
	copy(b[36:], "data")
	le.PutUint32(b[40:], uint32(len(b)-44))
	for i := 44; i < len(b); i++ {
		b[i] = byte(i*47 + i/977)
	}
	return b
}
func TestLocalCueLifecycle(t *testing.T) {
	ctx := t.Context()
	wav := wave(3)
	l, d := newLib(t, map[string][]byte{"A/disc.wav": wav, "A/disc.lrc": []byte("整轨歌词"), "A/cover.jpg": {1}, "A/list.m3u": []byte("disc.wav\n")})
	scan(t, l, 1)
	original, _ := l.ByPath("A/disc.wav")
	fav, _ := l.st.Favorites(ctx)
	pl, _ := l.st.CreateList(ctx, "清单")
	items := make([]store.ListItem, store.MaxListItems)
	for i := range items {
		items[i].Ref = fmt.Sprintf("on:%d", i)
	}
	items[1].Ref = "lib:" + original.ListPath()
	for _, v := range []store.ListRow{fav, pl} {
		if _, err := l.st.AddListItems(ctx, v.ID, items); err != nil {
			t.Fatal(err)
		}
	}
	put(t, d, "A/x.CUE", []byte(sheet))
	scan(t, l, 2)
	one, _ := l.Track(original.ID)
	if one.Title != "日出" || one.Cue == nil || one.Cover == "" {
		t.Fatal(one)
	}
	two := l.index().rows[1]
	if two.Title != "月落" || len(l.Find("月落", 10)) != 1 {
		t.Fatal(two)
	}
	if ps := l.FilePlaylists(); len(ps) != 1 || len(ps[0].Tracks) != 2 {
		t.Fatal(ps)
	}
	if v, err := l.Lyrics(two.Path); err != nil || v != "" {
		t.Fatal(v, err)
	}
	if paths, ok := l.FolderSubtreePaths(FolderID(SourceFiles, "A")); !ok || len(paths) != 2 {
		t.Fatal(paths)
	}
	l.SetRandomExcludedFolders(map[string]bool{FolderID(SourceFiles, "A"): true})
	if !l.RandomExcluded(two.ID) {
		t.Fatal("folder exclusion")
	}
	var pcm []byte
	for _, row := range []store.TrackRow{one, two} {
		m := l.Media(row.Path)
		r, err := m.Open(ctx)
		if err != nil {
			t.Fatal(err)
		}
		b, err := io.ReadAll(m.View(r, nil, 0))
		r.Close()
		if err != nil || string(b[:4]) != "RIFF" || int(binary.LittleEndian.Uint32(b[40:])) != len(b)-44 {
			t.Fatal(err)
		}
		pcm = append(pcm, b[44:]...)
	}
	if !bytes.Equal(pcm, wav[44:]) {
		t.Fatal("changed samples")
	}
	scan(t, l, 2)
	if l.Status().Last.Added != 0 {
		t.Fatal("unchanged album rewritten")
	}
	if err := os.Rename(filepath.Join(d, "A"), filepath.Join(d, "B")); err != nil {
		t.Fatal(err)
	}
	put(t, d, "B/x.CUE", []byte(strings.ReplaceAll(sheet, "月落", "月光")))
	scan(t, l, 2)
	if moved, ok := l.Track(two.ID); !ok || moved.Title != "月光" || moved.Path != two.Path {
		t.Fatal(moved)
	}
	for _, v := range []store.ListRow{fav, pl} {
		got, err := l.st.ListItems(ctx, v.ID)
		if err != nil || len(got) != len(items)+1 || got[0].Ref != items[0].Ref || got[1].Ref != "lib:"+one.ListPath() || got[2].Ref != "lib:"+two.ListPath() || got[len(got)-1].Ref != items[len(items)-1].Ref {
			t.Fatal(err, len(got))
		}
	}
	if err := os.Remove(filepath.Join(d, "B/x.CUE")); err != nil {
		t.Fatal(err)
	}
	cancelled, cancel := context.WithCancel(ctx)
	cancel()
	if l.Scan(cancelled) == nil || l.Size() != 2 {
		t.Fatal("canceled scan")
	}
	scan(t, l, 1)
	if r, ok := l.Track(original.ID); !ok || r.Path != "B/disc.wav" || r.Cue != nil {
		t.Fatal(r)
	}
	if _, err := l.Media(two.Path).Open(ctx); err == nil {
		t.Fatal("stale virtual path")
	}
	put(t, d, "B/x.CUE", []byte(sheet))
	scan(t, l, 2)
	if got, _ := l.st.ListItems(ctx, pl.ID); len(got) != len(items)+1 {
		t.Fatal(len(got))
	}
}
func TestLocalCueRejectOrPreferSingles(t *testing.T) {
	l, d := newLib(t, map[string][]byte{"disc.wav": wave(270), "x.cue": []byte(strings.ReplaceAll(sheet, "00:01:00", "37:12:00"))})
	scan(t, l, 1)
	if !strings.Contains(fmt.Sprint(l.Status().Last.SkippedBy), "37:12") {
		t.Fatal(l.Status())
	}
	put(t, d, "y.cue", []byte(sheet))
	scan(t, l, 1)
	if len(l.Status().Last.SkippedBy) == 0 {
		t.Fatal("conflict")
	}
	put(t, d, "x.cue", []byte(sheet))
	put(t, d, "disc.wav", wave(3))
	put(t, d, "01 - 日出.wav", wave(1))
	scan(t, l, 2)
	put(t, d, "02 - 月落.wav", wave(2))
	scan(t, l, 2)
	for _, r := range l.index().rows {
		if r.Cue != nil {
			t.Fatal(r)
		}
	}
}

func TestLocalCueExtraFolderAndIsolation(t *testing.T) {
	ctx := t.Context()
	wav := wave(3)
	// 主目录里带一个与整轨同目录的普通歌，验证未变更重扫仍走快路径且不重写。
	l, d := newLib(t, map[string][]byte{
		"A/disc.wav":  wav,
		"A/disc.cue":  []byte(sheet),
		"A/bonus.wav": wave(1),
		"M/song.mp3":  id3("普通歌", "歌手"),
		"M/song.cue":  []byte("FILE song.mp3 MP3\nTRACK 01 AUDIO\nINDEX 01 00:00:00\nTRACK 02 AUDIO\nINDEX 01 00:01:00\n"),
	})
	// 另加一个音乐文件夹，放整轨 WAV + CUE，验证额外目录作用域、收藏展开和目录内改名。
	extraDir := t.TempDir()
	if err := os.MkdirAll(filepath.Join(extraDir, "Live"), 0o755); err != nil {
		t.Fatal(err)
	}
	if err := os.WriteFile(filepath.Join(extraDir, "Live", "disc.wav"), wav, 0o644); err != nil {
		t.Fatal(err)
	}
	ef, err := l.AddFolder(ctx, extraDir)
	if err != nil {
		t.Fatal(err)
	}
	scan(t, l, 5) // A:2 + A/bonus + M/song + extra/Live/disc
	if l.Status().Last.SkippedBy["CUE 未分轨 · 暂不支持该格式分轨，已保留整轨"] != 1 {
		t.Fatalf("expected unsupported mp3 cue skip reason, got %+v", l.Status().Last.SkippedBy)
	}
	// 同目录有普通歌时，重扫不应重写未变更的整轨专辑。
	scan(t, l, 5)
	if l.Status().Last.Added != 0 {
		t.Fatalf("unchanged folder with extra wav rewritten: added=%d", l.Status().Last.Added)
	}
	// 给额外目录里的整轨建歌单引用并加 CUE，验证展开后位置和额外目录作用域正确。
	extraWhole, ok := l.ByPath(ef.Name + "/Live/disc.wav")
	if !ok {
		t.Fatal("missing extra whole track")
	}
	pl, _ := l.st.CreateList(ctx, "额外目录清单")
	if _, err := l.st.AddListItems(ctx, pl.ID, []store.ListItem{{Ref: "lib:" + extraWhole.ListPath()}}); err != nil {
		t.Fatal(err)
	}
	// 同时把原整轨加入单曲随机排除，拆分后应指到第一首。
	l.SetRandomExcluded(map[string]bool{extraWhole.ListPath(): true})
	if err := os.WriteFile(filepath.Join(extraDir, "Live", "x.cue"), []byte(sheet), 0o644); err != nil {
		t.Fatal(err)
	}
	scan(t, l, 6)
	first, ok := l.Track(extraWhole.ID)
	if !ok || first.Title != "日出" || first.Cue == nil || !strings.HasPrefix(first.Path, ef.Name+"/@cue/") {
		t.Fatalf("extra first track: %+v", first)
	}
	if !l.RandomExcluded(first.ID) {
		t.Fatal("whole-track random exclusion should point to track 1")
	}
	items, err := l.st.ListItems(ctx, pl.ID)
	if err != nil || len(items) != 2 || items[0].Ref != "lib:"+first.ListPath() {
		t.Fatalf("extra playlist items: %+v %v", items, err)
	}
	// 额外目录内移动整轨所在文件夹，编号保持不变。
	if err := os.Rename(filepath.Join(extraDir, "Live"), filepath.Join(extraDir, "Moved")); err != nil {
		t.Fatal(err)
	}
	scan(t, l, 6)
	if after, ok := l.Track(first.ID); !ok || after.Path != first.Path {
		t.Fatalf("extra move lost track: %+v", after)
	}
	// 单个子目录里的坏权限 .cue 不应打断其他目录扫描，也不应误删已有曲目。
	if os.Geteuid() != 0 {
		badCue := filepath.Join(d, "A", "denied.cue")
		if err := os.WriteFile(badCue, []byte(sheet), 0o000); err != nil {
			t.Fatal(err)
		}
		t.Cleanup(func() { os.Chmod(badCue, 0o644) })
		if err := l.Scan(ctx); err != nil {
			t.Fatalf("unreadable cue aborted scan: %v", err)
		}
		if l.Size() != 6 {
			t.Fatalf("unreadable cue dropped tracks: %d", l.Size())
		}
	}
	// 第一轨带 INDEX 00/01 前间隙时，从 INDEX 01 起切，所有单曲拼接与原文件 [start0, total) 逐采样一致。
	pregapSheet := "TITLE 序曲\nFILE disc.wav WAVE\nTRACK 01 AUDIO\nTITLE 一\nINDEX 00 00:00:00\nINDEX 01 00:00:30\nTRACK 02 AUDIO\nTITLE 二\nINDEX 01 00:01:45\n"
	l2, _ := newLib(t, map[string][]byte{"P/disc.wav": wav, "P/disc.cue": []byte(pregapSheet)})
	scan(t, l2, 2)
	rows := l2.index().rows
	if len(rows) != 2 || rows[0].Cue.Local.Start != (30*8000+37)/75 {
		t.Fatalf("pregap start: %+v", rows)
	}
	var joined []byte
	for _, r := range rows {
		m := l2.Media(r.Path)
		rd, err := m.Open(ctx)
		if err != nil {
			t.Fatal(err)
		}
		b, err := io.ReadAll(m.View(rd, nil, 0))
		rd.Close()
		if err != nil {
			t.Fatal(err)
		}
		joined = append(joined, b[44:]...)
	}
	wantStart := 44 + rows[0].Cue.Local.Start*2
	if !bytes.Equal(joined, wav[wantStart:]) {
		t.Fatal("pregap tracks pcm mismatch")
	}
}
