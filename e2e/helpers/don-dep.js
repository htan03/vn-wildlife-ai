// Chạy một lần sau mọi ca: đưa database kiểm thử về trạng thái ban đầu.
const { napLaiDuLieu } = require('./db');
module.exports = async () => napLaiDuLieu();
