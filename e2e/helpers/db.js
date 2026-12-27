// Đọc và chuẩn bị dữ liệu trong database kiểm thử bằng psql.
const { execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');

const GOC = path.resolve(__dirname, '..', '..');
// Chỉ nhận database có tên bắt đầu bằng vn_wildlife_test, để không bao giờ chạy nhầm trên database thật.
const DB = process.env.DB_THU || 'vn_wildlife_test';
if (!/^vn_wildlife_test\w*$/.test(DB)) throw new Error('Tên database kiểm thử không hợp lệ: ' + DB);

function timPsql() {
  const thuMuc = 'C:/Program Files/PostgreSQL';
  const banMoi = fs.readdirSync(thuMuc).sort((a, b) => b - a)[0];
  return path.join(thuMuc, banMoi, 'bin', 'psql.exe');
}

// Lấy mật khẩu PostgreSQL từ biến PGPASSWORD hoặc DB_PASSWORD, nếu chưa đặt thì đọc trong application.properties.
function matKhauDb() {
  const bien = process.env.PGPASSWORD || process.env.DB_PASSWORD;
  if (bien) return bien;
  const file = fs.readFileSync(path.join(GOC, 'backend/src/main/resources/application.properties'), 'utf8');
  const mk = file.match(/^spring\.datasource\.password=(.*)$/m)[1].trim();
  if (mk.startsWith('${')) throw new Error('Chưa có mật khẩu PostgreSQL. Hãy đặt biến DB_PASSWORD trước.');
  return mk;
}

function chayPsql(thamSo, noiDung) {
  return execFileSync(timPsql(),
    ['-h', 'localhost', '-U', 'postgres', '-d', DB, '-X', '-q', '-v', 'ON_ERROR_STOP=1', ...thamSo],
    { input: noiDung, encoding: 'utf8', env: { ...process.env, PGPASSWORD: matKhauDb(), PGCLIENTENCODING: 'UTF8',
      PGOPTIONS: '-c client_min_messages=warning' } });
}

// Chạy một câu SQL, trả về các dòng; mỗi dòng là mảng các cột.
function sql(cau) {
  const kq = chayPsql(['-A', '-t', '-F', '\t', '-f', '-'], cau).replace(/\r/g, '').trim();
  return kq ? kq.split('\n').map(dong => dong.split('\t')) : [];
}

// Lấy một giá trị duy nhất, ví dụ kết quả của count(*).
const motGiaTri = cau => sql(cau)[0]?.[0];

// Đưa database kiểm thử về trạng thái ban đầu.
// Trả tên, email và các ô chữ về như ban đầu. 004_test_data.sql không sửa lại các cột này.
function traLaiChuGoc() {
  const loai = "(SELECT id FROM species WHERE model_class_code = 'Soc_Bung_Do')";
  sql(`UPDATE species SET display_name = 'Sóc bụng đỏ', scientific_name = NULL, habitat = NULL, conservation_source = NULL,
       safety_advice = NULL, description_html = NULL WHERE id = ${loai}`);
  sql(`DELETE FROM species_local_names WHERE species_id = ${loai}`);
  sql(`DELETE FROM species_reference_sources WHERE species_id = ${loai}`);
  sql("UPDATE users SET email = 'user01@vnwildlife.test', display_name = 'Người dùng 01' WHERE id = '00000000-0000-4000-a000-000000000003'");
  sql("UPDATE users SET display_name = 'Quản trị viên' WHERE email = 'admin@vnwildlife.test'");
}

function napLaiDuLieu() {
  traLaiChuGoc(); // nếu lần chạy trước bị ngắt giữa chừng
  chayPsql(['-o', 'NUL', '-f', path.join(GOC, 'backend/src/main/resources/db/manual/004_test_data.sql')]);
}

// Chỉ xóa đóng góp, dùng giữa các ca để hàng chờ trống.
function xoaDongGop() {
  sql(`DELETE FROM diary_entries; DELETE FROM notifications;
       DELETE FROM submission_locations; DELETE FROM submissions;`);
}

module.exports = { traLaiChuGoc, sql, motGiaTri, napLaiDuLieu, xoaDongGop, GOC };
