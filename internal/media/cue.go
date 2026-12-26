package media

// CueSource is the identity available from the server's listing. It has
// no cut points. Size and rate here belong to the album, not the song.
type CueSource struct {
	Scope      string
	Format     string
	Size       int64
	Rate, Bits int
	DeclaredMS int64
}

// Cue is kept only for verified songs. A new scan generation gets its own
// cache key. Version identifies the actual audio, even across evictions.
type Cue struct {
	Source    CueSource
	CacheID   string
	Version   string
	MissingMS int64
}
