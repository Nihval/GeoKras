CREATE TABLE photos(
 id TEXT PRIMARY KEY NOT NULL,
 place_id TEXT NOT NULL REFERENCES places(id) ON DELETE CASCADE,
 url TEXT NOT NULL CHECK(url LIKE 'https://%'),
 credit TEXT NOT NULL,
 source TEXT NOT NULL CHECK(source LIKE 'https://%'),
 license TEXT NOT NULL CHECK(length(trim(license))>0),
 UNIQUE(place_id,url)
);
CREATE TABLE sync_state(id INTEGER PRIMARY KEY CHECK(id=1), synced_at INTEGER NOT NULL);
