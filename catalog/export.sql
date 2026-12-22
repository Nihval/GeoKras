SET NOCOUNT ON;
SET XACT_ABORT ON;
BEGIN TRANSACTION;
SELECT te.name name_en,te.localized_address address_en,te.short_description summary_en,te.history_text description_en,ce.name category_en,pub.slug id,c.code category_id,ct.name category_name,t.name,t.short_description summary,
 t.history_text description,a.address,a.latitude lat,a.longitude lon,pub.source_url source,
 CONVERT(varchar(33),a.updated_at,126) updated_at,
 JSON_QUERY((SELECT CONVERT(varchar(12),m.media_id) id,pub.slug place_id,m.url,r.credit,r.source_url source,r.license
 FROM dbo.attraction_media m JOIN dbo.catalog_photo_rights r ON r.media_id=m.media_id
 WHERE m.attraction_id=a.attraction_id AND r.published=1 ORDER BY m.sort_order,m.media_id FOR JSON PATH)) photos
FROM dbo.catalog_publications pub JOIN dbo.attractions a ON pub.attraction_id=a.attraction_id
JOIN dbo.attraction_translations t ON t.attraction_id=a.attraction_id AND t.language_code='ru'
JOIN dbo.categories c ON c.category_id=a.category_id
JOIN dbo.category_translations ct ON ct.category_id=c.category_id AND ct.language_code='ru'
LEFT JOIN dbo.attraction_translations te ON te.attraction_id=a.attraction_id AND te.language_code='en'
LEFT JOIN dbo.category_translations ce ON ce.category_id=c.category_id AND ce.language_code='en'
WHERE pub.published=1 AND a.is_active=1
ORDER BY pub.slug FOR JSON PATH;
COMMIT;
