// Chạy một lần trước mọi ca: chắc chắn backend đang nối vào database kiểm thử.
const { request } = require('@playwright/test');
const { sql, napLaiDuLieu } = require('./db');

module.exports = async config => {
  const baseURL = config.projects[0].use.baseURL;
  napLaiDuLieu();
  // Tạo một loài có tên ngẫu nhiên trong vn_wildlife_test rồi hỏi backend. Không thấy nghĩa là backend dùng database khác.
  const ten = 'PW ' + Date.now();
  sql(`INSERT INTO species (id, display_name) VALUES (gen_random_uuid(), '${ten}')`);
  const api = await request.newContext({ baseURL });
  try {
    const res = await api.get('/api/species', { params: { keyword: ten } });
    if (!(await res.text()).includes(ten)) {
      throw new Error('Backend không dùng vn_wildlife_test. Hãy chạy backend bằng postman/chay-backend-test.ps1.');
    }
  } finally {
    await api.dispose();
    sql(`DELETE FROM species WHERE display_name = '${ten}'`);
  }
};
