ALTER TABLE customer ADD COLUMN address VARCHAR(1000);
ALTER TABLE customer ADD COLUMN city VARCHAR(160);
ALTER TABLE customer ADD COLUMN neighborhood VARCHAR(160);

ALTER TABLE customer_order ADD COLUMN delivery_city_snapshot VARCHAR(160);
ALTER TABLE customer_order ADD COLUMN delivery_neighborhood_snapshot VARCHAR(160);
