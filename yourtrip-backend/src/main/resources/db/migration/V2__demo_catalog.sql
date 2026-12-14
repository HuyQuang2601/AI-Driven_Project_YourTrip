INSERT INTO area (city, name) VALUES ('Đà Nẵng', 'Sơn Trà'), ('Đà Nẵng', 'Hải Châu');
INSERT INTO destination (area_id, name, category, estimated_vnd, is_open)
SELECT id, 'Bãi biển Mỹ Khê', 'Biển', 0, TRUE FROM area WHERE name = 'Sơn Trà';
INSERT INTO destination (area_id, name, category, estimated_vnd, is_open)
SELECT id, 'Bảo tàng Điêu khắc Chăm', 'Văn hóa', 60000, TRUE FROM area WHERE name = 'Hải Châu';
INSERT INTO destination (area_id, name, category, estimated_vnd, is_open)
SELECT id, 'Chợ Hàn', 'Ẩm thực', 80000, FALSE FROM area WHERE name = 'Hải Châu';
INSERT INTO crowd_report SELECT id, 'WEEK', DATE '2026-12-07', 'QUIET', 'Dữ liệu minh họa' FROM area WHERE name = 'Sơn Trà';
INSERT INTO crowd_report SELECT id, 'MONTH', DATE '2026-12-01', 'BUSY', 'Dữ liệu minh họa' FROM area WHERE name = 'Hải Châu';
