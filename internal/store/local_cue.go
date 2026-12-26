package store

import (
	"context"
	"database/sql"
	"encoding/json"
	"errors"
	"strconv"
	"time"
)

// CueAsset describes one album, including physical singles which already exist.
type CueAsset struct {
	ID, Scope, Path, Fingerprint string
	Size, Modified               int64
	Members                      []string
	Starts                       []int64
}

func (s *Store) CueAsset(ctx context.Context, scope, path, fingerprint string) (a CueAsset, err error) {
	var raw []byte
	if fingerprint == "" {
		err = s.rd.QueryRowContext(ctx, "SELECT description FROM cue_assets WHERE scope=? AND path=?", scope, path).Scan(&raw)
	} else {
		err = s.rd.QueryRowContext(ctx, "SELECT description FROM cue_assets WHERE scope=? AND fingerprint=? GROUP BY scope HAVING COUNT(*)=1", scope, fingerprint).Scan(&raw)
	}
	if errors.Is(err, sql.ErrNoRows) {
		return a, nil
	}
	if err == nil {
		err = json.Unmarshal(raw, &a)
	}
	return
}
func (s *Store) CueFrames(ctx context.Context, id string) ([]byte, int64, int64, error) {
	var raw, data []byte
	err := s.rd.QueryRowContext(ctx, "SELECT description, frames FROM cue_assets WHERE id=?", id).Scan(&raw, &data)
	if err != nil {
		return nil, 0, 0, err
	}
	var a CueAsset
	if err := json.Unmarshal(raw, &a); err != nil {
		return nil, 0, 0, err
	}
	return data, a.Size, a.Modified, nil
}

// ClearCueFrames 清空指定曲库作用域下缓存的帧索引（换曲库或移除额外目录后释放大 BLOB，保留描述以便切回认回编号）。
func (s *Store) ClearCueFrames(ctx context.Context, scope string) error {
	_, err := s.db.ExecContext(ctx, "UPDATE cue_assets SET frames=NULL WHERE scope=?", scope)
	return err
}

// DropCueAssets 删除已确认不存在于磁盘的整轨资产记录及其帧索引。
func (s *Store) DropCueAssets(ctx context.Context, ids []string) error {
	if len(ids) == 0 {
		return nil
	}
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	stmt, err := tx.PrepareContext(ctx, "DELETE FROM cue_assets WHERE id=?")
	if err != nil {
		return err
	}
	defer stmt.Close()
	for _, id := range ids {
		if _, err := stmt.ExecContext(ctx, id); err != nil {
			return err
		}
	}
	return tx.Commit()
}

// PublishCue switches a group and its list references in the same transaction.
// Rename the whole track to the first virtual song, retaining numeric references.
type CueChange struct {
	Asset    *CueAsset
	Frames   []byte
	From, To string
	Rows     []TrackRow
	Drop     []int64
	Replace  map[string][]TrackRow
}

func (s *Store) PublishCue(ctx context.Context, scanID int64, c CueChange) error {
	tx, err := s.db.BeginTx(ctx, nil)
	if err != nil {
		return err
	}
	defer tx.Rollback()
	if a := c.Asset; a != nil {
		raw, err := json.Marshal(a)
		if err != nil {
			return err
		}
		if _, err = tx.ExecContext(ctx, "INSERT INTO cue_assets(id,scope,path,fingerprint,description,frames) VALUES(?,?,?,?,?,?) ON CONFLICT(id) DO UPDATE SET path=excluded.path,fingerprint=excluded.fingerprint,description=excluded.description,frames=COALESCE(excluded.frames,cue_assets.frames)", a.ID, a.Scope, a.Path, a.Fingerprint, raw, c.Frames); err != nil {
			return err
		}
	}
	if c.From != "" {
		if _, err = tx.ExecContext(ctx, "UPDATE tracks SET path=? WHERE path=? AND guid=''", c.To, c.From); err != nil {
			return err
		}
	}
	if err = saveTracks(ctx, tx, scanID, c.Rows, nil); err != nil {
		return err
	}
	for _, id := range c.Drop {
		if _, err = tx.ExecContext(ctx, "DELETE FROM tracks WHERE id=?", id); err != nil {
			return err
		}
		if _, err = recordLibraryChangeTx(ctx, tx, EntityTrack, strconv.FormatInt(id, 10), ChangeDelete); err != nil {
			return err
		}
	}
	if err = rewriteCueLists(ctx, tx, c.Replace); err != nil {
		return err
	}
	return tx.Commit()
}

// A migration may exceed the normal add limit. Keep the entire tail editable,
// with subsequent additions still checked by AddListItemsCounted.
func rewriteCueLists(ctx context.Context, tx *sql.Tx, replace map[string][]TrackRow) error {
	ids := map[int64]bool{}
	for p, tracks := range replace {
		rows, err := tx.QueryContext(ctx, "SELECT list_id FROM list_items WHERE ref=? AND list_id IN (SELECT id FROM lists WHERE kind IN ('favorites','playlist'))", "lib:"+p)
		if err != nil {
			return err
		}
		for rows.Next() {
			var id int64
			if err := rows.Scan(&id); err != nil {
				rows.Close()
				return err
			}
			ids[id] = true
		}
		rows.Close()
		if err := rows.Err(); err != nil {
			return err
		}
		if _, err = tx.ExecContext(ctx, "UPDATE playlist_progress SET track_path=?, position_ms=0 WHERE track_path=?", tracks[0].ListPath(), p); err != nil {
			return err
		}
	}
	for id := range ids {
		rows, err := tx.QueryContext(ctx, "SELECT ref,title,artist,album,duration_ms,song,added_ms FROM list_items WHERE list_id=? ORDER BY pos", id)
		if err != nil {
			return err
		}
		var out []ListItem
		seen := map[string]bool{}
		add := func(item ListItem) {
			if item.Ref != "" && seen[item.Ref] {
				return
			}
			seen[item.Ref] = true
			out = append(out, item)
		}
		for rows.Next() {
			var it ListItem
			if err = rows.Scan(&it.Ref, &it.Title, &it.Artist, &it.Album, &it.DurationMS, &it.Song, &it.AddedMS); err != nil {
				rows.Close()
				return err
			}
			if len(it.Ref) > 4 && it.Ref[:4] == "lib:" && replace[it.Ref[4:]] != nil {
				for _, t := range replace[it.Ref[4:]] {
					add(ListItem{Ref: "lib:" + t.ListPath(), Title: t.Title, Artist: t.Artist, Album: t.Album, DurationMS: t.DurationMS, AddedMS: it.AddedMS})
				}
			} else {
				add(it)
			}
		}
		rows.Close()
		if err := rows.Err(); err != nil {
			return err
		}
		if _, err = tx.ExecContext(ctx, "DELETE FROM list_items WHERE list_id=?", id); err != nil {
			return err
		}
		stmt, err := tx.PrepareContext(ctx, "INSERT INTO list_items(list_id,pos,ref,title,artist,album,duration_ms,song,added_ms) VALUES(?,?,?,?,?,?,?,?,?)")
		if err != nil {
			return err
		}
		for i, it := range out {
			if _, err = stmt.ExecContext(ctx, id, i, it.Ref, it.Title, it.Artist, it.Album, it.DurationMS, it.Song, it.AddedMS); err != nil {
				stmt.Close()
				return err
			}
		}
		stmt.Close()
		if _, err = tx.ExecContext(ctx, "UPDATE lists SET updated_ms=? WHERE id=?", time.Now().UnixMilli(), id); err != nil {
			return err
		}
	}
	return nil
}

// CueAlbums reads only descriptions, never the frame blobs.
func (s *Store) CueAlbums(ctx context.Context) ([]CueAsset, error) {
	rows, err := s.rd.QueryContext(ctx, "SELECT description FROM cue_assets")
	if err != nil {
		return nil, err
	}
	defer rows.Close()
	var out []CueAsset
	for rows.Next() {
		var a CueAsset
		var b []byte
		if err = rows.Scan(&b); err != nil {
			return nil, err
		}
		if err = json.Unmarshal(b, &a); err != nil {
			return nil, err
		}
		out = append(out, a)
	}
	return out, rows.Err()
}
