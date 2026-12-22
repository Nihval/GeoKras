SET XACT_ABORT ON;
BEGIN TRANSACTION;
IF NOT EXISTS(SELECT 1 FROM dbo.languages WHERE language_code='en')
 INSERT dbo.languages(language_code,name,is_active,is_default) VALUES('en',N'English',1,0);
IF COL_LENGTH('dbo.attraction_translations','localized_address') IS NULL
 ALTER TABLE dbo.attraction_translations ADD localized_address nvarchar(500) NULL;
SELECT p.attraction_id,a.category_id,j.* INTO #en
FROM OPENJSON(@payload) WITH (id varchar(100),name nvarchar(255),address nvarchar(500),summary nvarchar(500),description nvarchar(max),category nvarchar(100)) j
JOIN dbo.catalog_publications p ON p.slug=j.id JOIN dbo.attractions a ON a.attraction_id=p.attraction_id;
IF (SELECT COUNT(DISTINCT attraction_id) FROM #en)<>20 THROW 51000,'Missing places',1;
INSERT dbo.category_translations(category_id,language_code,name)
 SELECT DISTINCT category_id,'en',category FROM #en e WHERE NOT EXISTS
 (SELECT 1 FROM dbo.category_translations t WHERE t.category_id=e.category_id AND language_code='en');
EXEC(N'INSERT dbo.attraction_translations(attraction_id,language_code,name,short_description,history_text,localized_address)
 SELECT attraction_id,''en'',name,summary,description,address FROM #en e WHERE NOT EXISTS
 (SELECT 1 FROM dbo.attraction_translations t WHERE t.attraction_id=e.attraction_id AND language_code=''en'')');
DROP TABLE #en;
COMMIT;
