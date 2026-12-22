CREATE TABLE categories(
 id TEXT PRIMARY KEY NOT NULL CHECK(length(trim(id))>0),
 name TEXT NOT NULL UNIQUE CHECK(length(trim(name))>0)
);
CREATE TABLE places(
 id TEXT PRIMARY KEY NOT NULL CHECK(length(trim(id))>0),
 category_id TEXT NOT NULL REFERENCES categories(id),
 name TEXT NOT NULL CHECK(length(trim(name))>0),
 summary TEXT NOT NULL,
 description TEXT NOT NULL,
 address TEXT NOT NULL,
 lat REAL NOT NULL CHECK(lat BETWEEN -90 AND 90),
 lon REAL NOT NULL CHECK(lon BETWEEN -180 AND 180),
 source TEXT NOT NULL CHECK(source LIKE 'https://%'),
 updated_at TEXT NOT NULL CHECK(datetime(updated_at) IS NOT NULL)
);
CREATE INDEX places_category ON places(category_id);
