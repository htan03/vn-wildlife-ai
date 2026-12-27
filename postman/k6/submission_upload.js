// NFR-01: 20 người dùng đồng thời gửi đóng góp kèm ảnh khoảng 2 MB, mỗi người 5 lần
import http from 'k6/http';
import { check } from 'k6';
// Tạo UUID v4 cục bộ, không tải thư viện ngoài
const uuidv4 = () => 'xxxxxxxx-xxxx-4xxx-yxxx-xxxxxxxxxxxx'.replace(/[xy]/g, c => { const r = Math.random() * 16 | 0; return (c === 'x' ? r : (r & 0x3 | 0x8)).toString(16); });
const BASE = 'http://127.0.0.1:8080';
const photo = open('./photo_2MB.jpg', 'b');
export const options = {
  scenarios: { upload: { executor: 'per-vu-iterations', vus: 20, iterations: 5, maxDuration: '3m' } },
  thresholds: { http_req_duration: ['p(95)<3000'], 'checks': ['rate==1'] },
};
export function setup() {
  const r = http.post(`${BASE}/api/auth/login`, JSON.stringify({ email: 'user01@vnwildlife.test', password: 'User01@123' }),
    { headers: { 'Content-Type': 'application/json' }, tags: { name: 'login' } });
  return r.json('accessToken');
}
export default function (token) {
  const metadata = JSON.stringify({ clientSubmissionId: uuidv4(), capturedAt: '2026-12-01T08:00:00Z',
    modelVersion: 'V3', modelClassCode: 'Ran_Luc', confidence: 0.85 });
  const body = { metadata: http.file(metadata, 'metadata.json', 'application/json'), image: http.file(photo, 'photo.jpg', 'image/jpeg') };
  const r = http.post(`${BASE}/api/submissions`, body, { headers: { Authorization: `Bearer ${token}` } });
  check(r, { 'gửi đóng góp 201': x => x.status === 201 });
}
