ALTER TABLE destination ADD COLUMN interest VARCHAR(80) NOT NULL DEFAULT 'Khám phá';
UPDATE destination SET interest = 'Thư giãn' WHERE category = 'Biển';
UPDATE destination SET interest = 'Lịch sử' WHERE category = 'Văn hóa';
UPDATE destination SET interest = 'Trải nghiệm địa phương' WHERE category = 'Ẩm thực';
