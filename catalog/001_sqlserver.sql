-- Catalog subset for a fresh database. Existing GeoKras tables are left intact.
SET XACT_ABORT ON;
IF DB_NAME() <> 'geokras_db' THROW 50000, 'Expected geokras_db', 1;
BEGIN TRANSACTION;
IF OBJECT_ID('dbo.languages') IS NULL CREATE TABLE dbo.languages(
 language_code char(2) PRIMARY KEY, name nvarchar(50) NOT NULL,
 is_active bit NOT NULL DEFAULT 1, is_default bit NOT NULL DEFAULT 0);
IF OBJECT_ID('dbo.cities') IS NULL CREATE TABLE dbo.cities(
 city_id int IDENTITY PRIMARY KEY,center_lat numeric(9,6) NOT NULL,center_lon numeric(9,6) NOT NULL);
IF OBJECT_ID('dbo.city_translations') IS NULL CREATE TABLE dbo.city_translations(
 city_id int REFERENCES dbo.cities,language_code char(2) REFERENCES dbo.languages,
 name nvarchar(100) NOT NULL,country nvarchar(100),PRIMARY KEY(city_id,language_code));
IF OBJECT_ID('dbo.categories') IS NULL CREATE TABLE dbo.categories(
 category_id int IDENTITY PRIMARY KEY,code nvarchar(50) NOT NULL UNIQUE);
IF OBJECT_ID('dbo.category_translations') IS NULL CREATE TABLE dbo.category_translations(
 category_id int REFERENCES dbo.categories,language_code char(2) REFERENCES dbo.languages,
 name nvarchar(100) NOT NULL, PRIMARY KEY(category_id,language_code));
IF OBJECT_ID('dbo.attractions') IS NULL CREATE TABLE dbo.attractions(
 attraction_id int IDENTITY PRIMARY KEY,city_id int NOT NULL REFERENCES dbo.cities,
 category_id int NOT NULL REFERENCES dbo.categories,
 latitude numeric(9,6) NOT NULL CHECK(latitude BETWEEN -90 AND 90),
 longitude numeric(9,6) NOT NULL CHECK(longitude BETWEEN -180 AND 180),
 geofence_radius_m int NOT NULL DEFAULT 150 CHECK(geofence_radius_m>0),
 address nvarchar(300),working_hours nvarchar(100),is_active bit NOT NULL DEFAULT 1,
 created_at datetime2 NOT NULL DEFAULT sysdatetime(),updated_at datetime2 NOT NULL DEFAULT sysdatetime());
IF OBJECT_ID('dbo.attraction_translations') IS NULL CREATE TABLE dbo.attraction_translations(
 attraction_id int REFERENCES dbo.attractions, language_code char(2) REFERENCES dbo.languages,
 name nvarchar(200) NOT NULL,short_description nvarchar(max),history_text nvarchar(max),
 PRIMARY KEY(attraction_id,language_code));
IF OBJECT_ID('dbo.attraction_media') IS NULL CREATE TABLE dbo.attraction_media(
 media_id int IDENTITY PRIMARY KEY,attraction_id int NOT NULL REFERENCES dbo.attractions,
 url nvarchar(500) NOT NULL,sort_order int NOT NULL DEFAULT 0);
IF OBJECT_ID('dbo.catalog_publications') IS NULL CREATE TABLE dbo.catalog_publications(
 attraction_id int PRIMARY KEY REFERENCES dbo.attractions(attraction_id) ON DELETE CASCADE,
 slug varchar(80) NOT NULL UNIQUE CHECK(slug<>'' AND slug NOT LIKE '%[^a-z0-9-]%'),
 source_url nvarchar(1000) NOT NULL CHECK(source_url LIKE 'https://%'),
 published bit NOT NULL DEFAULT 0);
IF OBJECT_ID('dbo.catalog_photo_rights') IS NULL CREATE TABLE dbo.catalog_photo_rights(
 media_id int PRIMARY KEY REFERENCES dbo.attraction_media(media_id) ON DELETE CASCADE,
 credit nvarchar(300) NOT NULL,license nvarchar(200) NOT NULL,
 source_url nvarchar(1000) NOT NULL CHECK(source_url LIKE 'https://%'),
 published bit NOT NULL DEFAULT 0);
COMMIT;
