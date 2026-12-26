package api

import (
	"bytes"
	"context"
	"encoding/binary"
	"encoding/json"
	"fmt"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync/atomic"
	"testing"
	"time"

	"trackferry/internal/feiniu"
	"trackferry/internal/library"
	"trackferry/internal/stream"
	"trackferry/internal/takeover"
)

func TestFeiniuCuePlayback(t *testing.T) {
	// The original would serve an entire album. No playback path may ask for it.
	var originals, starts atomic.Int32
	var broken, changed atomic.Bool
	frame := make([]byte, 960)
	copy(frame, []byte{0xff, 0xfb, 0xe4, 0x64})
	audio := bytes.Repeat(frame, 80)
	segment := binary.BigEndian.AppendUint32(nil, uint32(8+len(audio)))
	segment = append(append(segment, "mdat"...), audio...)
	nas := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		reply := func(data any) {
			w.Header().Set("Content-Type", "application/json")
			json.NewEncoder(w).Encode(map[string]any{"code": 0, "data": data})
		}
		switch strings.TrimPrefix(r.URL.Path, "/music/api/v1") {
		case "/track/list":
			song := feiniu.Song{GUID: "cue", Cue: true, Title: "第十首", TrackNo: 10, Duration: 2880}
			song.Audio.Path, song.Audio.Size, song.Audio.SampleRate, song.Audio.Bits = "disc.flac", 500000000, 48000, 24
			reply(map[string]any{"list": []feiniu.Song{song}, "total": 1})
		case "/track/transcode":
			starts.Add(1)
			if broken.Load() {
				reply(map[string]any{"status": "error", "errno": 8192})
				return
			}
			reply(map[string]any{"status": "success", "url": "/music/api/v1/track/hls/cue/index.m3u8"})
		case "/track/hls/cue/index.m3u8":
			fmt.Fprint(w, "#EXTM3U\n#EXTINF:1.92,\n1.m4s\n#EXTINF:0.96,\n2.m4s\n#EXT-X-ENDLIST\n")
		case "/track/hls/cue/1.m4s":
			if changed.Load() {
				other := bytes.Clone(segment)
				other[len(other)-1]++ // different encoding, same frame count, size and bitrate
				w.Write(other)
				return
			}
			w.Write(segment)
		case "/track/hls/cue/2.m4s":
			http.NotFound(w, r)
		case "/track/transcode/quit", "/track/transcode/heartbeat":
			reply(nil)
		case "/lyric/list":
			reply(map[string]any{"list": []map[string]string{{"content": "本首歌词"}}})
		case "/track/stream":
			originals.Add(1)
			w.Write([]byte("fLaC entire album"))
		default:
			http.NotFound(w, r)
		}
	}))
	defer nas.Close()
	file := filepath.Join(t.TempDir(), "fake.json")
	data, _ := json.Marshal(feiniu.Session{Base: nas.URL, Token: "fake"})
	if err := os.WriteFile(file, data, 0600); err != nil {
		t.Fatal(err)
	}
	fn, err := feiniu.NewManager(file)
	if err != nil {
		t.Fatal(err)
	}
	s, _, _ := setupClientTestServer(t)
	lib := s.Library
	lib.Servers = []library.Server{library.Feiniu{FeiniuAPI: fn}}
	s.Stream.SetBase("http://music.example.com")
	s.Stream.MP3 = stream.NewMP3("unused", t.TempDir(), 1<<20)
	lib.CueCache = &feiniu.CueCache{Manager: fn, MP3: s.Stream.MP3}
	fn.IndexedCue = lib.IsCue
	s.Stream.Media = lib.Media
	s.Stream.RemotePrefixes = []string{library.RemotePrefix}
	s.Stream.Remote = func(string) (stream.Opener, string) { t.Error("attempted album playback"); return nil, "" }
	s.Router.Openable = s.Stream.Openable
	ctx, cancel := context.WithCancel(t.Context())
	done := make(chan struct{})
	go func() { defer close(done); lib.Run(ctx) }()
	defer func() { cancel(); <-done }()
	deadline := time.Now().Add(10 * time.Second)
	for lib.Status().Last == nil || lib.Status().Last.CuePending > 0 {
		if time.Now().After(deadline) {
			t.Fatalf("scan: %+v", lib.Status())
		}
		time.Sleep(5 * time.Millisecond)
	}
	song, ok := lib.ByPath("fn:cue")
	if !ok || song.Size != int64(len(audio)) || song.DurationMS != 1920 || song.Format != "mp3" || song.Bits != 0 {
		t.Fatalf("track %+v report %+v", song, lib.Status().Last)
	}
	if l, _, err := lib.RemoteLyrics(ctx, song); err != nil || l != "本首歌词" {
		t.Fatal(l, err)
	}
	id := strconv.FormatInt(song.ID, 10)
	h := s.Handler()
	token := issueTestClientToken(t, h)
	etag := `"` + s.clientTrackFrom(song).MediaVersion + `"`
	if etag == `""` {
		t.Fatal("missing media version")
	}
	if r := clientCall(h, "GET", clientAPI+"/stream/"+id, "", "", nil, ""); r.Code != 401 {
		t.Fatalf("no login: %d", r.Code)
	}
	raw, err := os.ReadFile("../../native-core/testdata/feiniu_cue.json")
	if err != nil {
		t.Fatal(err)
	}
	var choices []struct {
		Quality, Codec, Format string
		Kbps                   int
	}
	if err := json.Unmarshal(raw, &choices); err != nil || len(choices) != 4 {
		t.Fatal(err)
	}
	for _, choice := range choices {
		query := "?quality=" + choice.Quality + "&codec=" + choice.Codec
		for _, action := range []string{"/download/", "/stream/"} {
			path := clientAPI + action + id + query
			w := clientCall(h, "GET", path, token, "", map[string]string{"Range": "bytes=123-456", "If-Range": etag}, "")
			if w.Code != 206 || !bytes.Equal(w.Body.Bytes(), audio[123:457]) || w.Header().Get("ETag") != etag || w.Header().Get("Content-Type") != "audio/mpeg" || w.Header().Get("Content-Range") != "bytes 123-456/76800" {
				t.Fatal(path, w.Code, w.Header(), w.Body.Len())
			}
			if action == "/download/" && !strings.Contains(w.Header().Get("Content-Disposition"), ".mp3") {
				t.Fatal(w.Header())
			}
			w = clientCall(h, "HEAD", path, token, "", nil, "")
			if w.Code != 200 || w.Header().Get("Content-Length") != "76800" || w.Body.Len() != 0 {
				t.Fatal(w.Code, w.Header())
			}
			if r := clientCall(h, "GET", path, token, "", map[string]string{"If-None-Match": etag}, ""); r.Code != 304 {
				t.Fatal(r.Code)
			}
		}
		for _, handler := range []http.HandlerFunc{s.hereAudio, s.tvAudio} {
			rec := httptest.NewRecorder()
			handler(rec, httptest.NewRequest("GET", "/"+query+"&track="+id+"&index=1&kbps=128", nil))
			if rec.Code != 200 || !bytes.Equal(rec.Body.Bytes(), audio) || rec.Header().Get("ETag") != etag {
				t.Fatal(rec.Code, rec.Header())
			}
		}
		w := httptest.NewRecorder()
		s.tech(w, httptest.NewRequest("GET", "/api/tech?track="+id+"&kbps="+choice.Quality+"&codec="+choice.Codec, nil))
		var v techView
		if err := json.Unmarshal(w.Body.Bytes(), &v); err != nil || v.Format != choice.Format || v.Kbps != choice.Kbps || !v.Cue || !v.Known || v.From == "" || v.Origin != "feiniu" || v.MissingTailMS != 960 {
			t.Fatal(v, err)
		}
	}
	d := takeover.Dispatcher{Streams: s.Stream, Log: s.Log, MP3: func(string) bool { return true }}
	route, ok := s.Router.Next(song.ID, "")
	if !ok {
		t.Fatal("song not playable")
	}
	tr, ok, err := d.TrackOf("fake", route, nil)
	if err != nil || !ok || !strings.HasSuffix(tr.URL, ".mp3") || !tr.Seekable {
		t.Fatal(ok, err, tr.URL)
	}
	w := httptest.NewRecorder()
	s.Stream.ServeHTTP(w, httptest.NewRequest("GET", tr.URL, nil))
	if w.Code != 200 || !bytes.Equal(w.Body.Bytes(), audio) {
		t.Fatal(w.Code, w.Body.Len())
	}
	if starts.Load() != 1 {
		t.Fatal(starts.Load())
	}
	// Rebuilding different bytes must not mix versions across a ranged download.
	changed.Store(true)
	s.Stream.MP3.SetDir(t.TempDir())
	path := clientAPI + "/download/" + id
	if r := clientCall(h, "GET", path, token, "", nil, ""); r.Code != 502 || s.Stream.Openable(song.Path) {
		t.Fatal("old version still available", r.Code)
	}
	if err := lib.Scan(ctx); err != nil {
		t.Fatal(err)
	}
	deadline = time.Now().Add(5 * time.Second)
	for lib.Status().Last.CuePending != 0 {
		if time.Now().After(deadline) {
			t.Fatal("reverification did not finish")
		}
		time.Sleep(5 * time.Millisecond)
	}
	next, ok := lib.Track(song.ID)
	if !ok || !s.Stream.Openable(song.Path) || next.Cue.Version == song.Cue.Version {
		t.Fatal("next scan did not publish a new version")
	}
	w = clientCall(h, "GET", path, token, "", map[string]string{"Range": "bytes=123-456", "If-Range": etag}, "")
	want := bytes.Clone(audio)
	want[len(want)-1]++
	if w.Code != 200 || !bytes.Equal(w.Body.Bytes(), want) || w.Header().Get("ETag") != strconv.Quote(next.Cue.Version) {
		t.Fatal(w.Code, w.Header())
	}
	w = httptest.NewRecorder()
	s.Stream.ServeHTTP(w, httptest.NewRequest("GET", tr.URL, nil))
	if w.Code != 502 {
		t.Fatal("old speaker token served new audio", w.Code)
	}
	// Eviction followed by failure must not reach a fallback even with ffmpeg configured.
	broken.Store(true)
	s.Stream.MP3.SetDir(t.TempDir())
	w = clientCall(h, "GET", clientAPI+"/download/"+id+"?quality=128&codec=aac", token, "", nil, "")
	if w.Code != 502 || bytes.Contains(w.Body.Bytes(), audio) || w.Header().Get("Content-Disposition") != "" || w.Header().Get("ETag") != "" {
		t.Fatal(w.Code)
	}
	if _, ok, err := d.TrackOf("fake", route, nil); ok || err == nil {
		t.Fatal(ok, err)
	}
	if originals.Load() != 0 {
		t.Fatal("requested whole album", originals.Load())
	}
}
