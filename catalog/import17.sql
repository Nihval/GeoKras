SET XACT_ABORT ON;
SET QUOTED_IDENTIFIER ON;
SET NOCOUNT ON;
IF DB_NAME()<>'geokras_db' THROW 50000,'Expected geokras_db',1;
BEGIN TRANSACTION;
DECLARE @city int=(SELECT city_id FROM dbo.city_translations WHERE language_code='ru' AND name=N'Красноярск');
IF @city IS NULL THROW 50001,'Apply 002_sample.sql first',1;
DECLARE @row nvarchar(max),@a int,@c int,@m int,@slug varchar(80),@url nvarchar(500);
IF (SELECT COUNT(DISTINCT JSON_VALUE(value,'$.id')) FROM OPENJSON(@payload))<>20 THROW 50002,'Expected 20 places',1;
DECLARE places17 CURSOR LOCAL FAST_FORWARD FOR SELECT value FROM OPENJSON(@payload);
OPEN places17;
FETCH NEXT FROM places17 INTO @row;
WHILE @@FETCH_STATUS=0
BEGIN
 SET @slug=JSON_VALUE(@row,'$.id');
 SET @url=JSON_VALUE(@row,'$.url');
 SET @c=(SELECT category_id FROM dbo.categories WHERE code=JSON_VALUE(@row,'$.category_id'));
 IF @c IS NULL BEGIN
   INSERT dbo.categories(code) VALUES(JSON_VALUE(@row,'$.category_id'));
   SET @c=SCOPE_IDENTITY();
 END;
 IF NOT EXISTS(SELECT 1 FROM dbo.category_translations WHERE category_id=@c AND language_code='ru')
   INSERT dbo.category_translations(category_id,language_code,name) VALUES(@c,'ru',JSON_VALUE(@row,'$.category_name'));
 SET @a=(SELECT attraction_id FROM dbo.catalog_publications WHERE slug=@slug);
 IF @a IS NULL BEGIN
   IF EXISTS(SELECT 1 FROM dbo.attraction_translations WHERE name=JSON_VALUE(@row,'$.name') AND language_code='ru')
      THROW 50003,'Duplicate attraction name',1;
   INSERT dbo.attractions(city_id,category_id,latitude,longitude,address)
    VALUES(@city,@c,JSON_VALUE(@row,'$.lat'),JSON_VALUE(@row,'$.lon'),JSON_VALUE(@row,'$.address'));
   SET @a=SCOPE_IDENTITY();
   INSERT dbo.attraction_translations(attraction_id,language_code,name,short_description,history_text)
    VALUES(@a,'ru',JSON_VALUE(@row,'$.name'),JSON_VALUE(@row,'$.summary'),JSON_VALUE(@row,'$.description'));
   INSERT dbo.catalog_publications(attraction_id,slug,source_url,published) VALUES(@a,@slug,JSON_VALUE(@row,'$.source'),1);
 END;
 IF @slug='paraskeva' AND NOT EXISTS(SELECT 1 FROM dbo.attraction_media WHERE attraction_id=@a) BEGIN
    UPDATE dbo.attractions SET latitude=JSON_VALUE(@row,'$.lat'),longitude=JSON_VALUE(@row,'$.lon'),updated_at=sysdatetime() WHERE attraction_id=@a;
 END;
 IF @slug='clock' UPDATE dbo.attractions SET latitude=56.009457,longitude=92.872254,updated_at=sysdatetime() WHERE attraction_id=@a AND latitude=56.009469 AND longitude=92.872549;
 SET @m=(SELECT media_id FROM dbo.attraction_media WHERE attraction_id=@a AND url=@url);
 IF @m IS NULL BEGIN
    INSERT dbo.attraction_media(attraction_id,url) VALUES(@a,@url);
    SET @m=SCOPE_IDENTITY();
    INSERT dbo.catalog_photo_rights(media_id,credit,license,source_url,published) VALUES(@m,JSON_VALUE(@row,'$.credit'),JSON_VALUE(@row,'$.license'),JSON_VALUE(@row,'$.photo_source'),1);
 END;
 FETCH NEXT FROM places17 INTO @row;
END;
CLOSE places17;
DEALLOCATE places17;
COMMIT;
