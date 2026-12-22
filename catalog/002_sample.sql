SET XACT_ABORT ON;
IF DB_NAME()<>'geokras_db' THROW 50000,'Expected geokras_db',1;
BEGIN TRANSACTION;
IF NOT EXISTS(SELECT 1 FROM dbo.catalog_publications WHERE slug='paraskeva')
BEGIN
 IF EXISTS(SELECT 1 FROM dbo.attraction_translations WHERE name=N'Часовня Параскевы Пятницы')
    THROW 50001,'Check existing attraction before publishing',1;
 IF NOT EXISTS(SELECT 1 FROM dbo.languages WHERE language_code='ru')
    INSERT dbo.languages(language_code,name,is_default) SELECT 'ru',N'Русский',CASE WHEN EXISTS(SELECT 1 FROM dbo.languages WHERE is_default=1) THEN 0 ELSE 1 END;
 DECLARE @city int=(SELECT city_id FROM dbo.city_translations WHERE language_code='ru' AND name=N'Красноярск');
 IF @city IS NULL BEGIN
    INSERT dbo.cities(center_lat,center_lon) VALUES(56.01,92.86);
    SET @city=SCOPE_IDENTITY();
    INSERT dbo.city_translations(city_id,language_code,name,country) VALUES(@city,'ru',N'Красноярск',N'Россия');
 END;
 DECLARE @category int=(SELECT category_id FROM dbo.categories WHERE code='architecture');
 IF @category IS NULL BEGIN
    INSERT dbo.categories(code) VALUES('architecture');
    SET @category=SCOPE_IDENTITY();
 END;
 IF NOT EXISTS(SELECT 1 FROM dbo.category_translations WHERE category_id=@category AND language_code='ru')
    INSERT dbo.category_translations(category_id,language_code,name) VALUES(@category,'ru',N'Архитектура');
 INSERT dbo.attractions(city_id,category_id,latitude,longitude,address)
 VALUES(@city,@category,56.023620,92.859710,N'Красноярск, ул. Степана Разина, 51А');
 DECLARE @place int=SCOPE_IDENTITY();
 INSERT dbo.attraction_translations(attraction_id,language_code,name,short_description,history_text)
 VALUES(@place,'ru',N'Часовня Параскевы Пятницы',N'Часовня на Караульной горе',N'На месте старой сторожевой вышки возвели часовню. С вершины открывается вид на Красноярск.');
 INSERT dbo.catalog_publications(attraction_id,slug,source_url,published)
 VALUES(@place,'paraskeva','https://sobory.ru/article/?object=00952',1);
END;
COMMIT;
