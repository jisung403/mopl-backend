// 로그인 헬퍼. 계정 정보는 환경 변수(K6_EMAIL, K6_PASSWORD)로만 받는다.
import http from 'k6/http';
import { fail } from 'k6';

// GET /api/auth/csrf-token 이 XSRF-TOKEN 쿠키를 심는다
function csrfToken(baseUrl) {
  const res = http.get(`${baseUrl}/api/auth/csrf-token`);
  const cookie = http.cookieJar().cookiesForURL(baseUrl)['XSRF-TOKEN'];
  if (res.status >= 300 || !cookie) fail(`csrf-token failed: ${res.status}`);
  return cookie[0];
}

export function signIn(baseUrl, email, password) {
  if (!email || !password) fail('K6_EMAIL / K6_PASSWORD not set');
  const res = http.post(
    `${baseUrl}/api/auth/sign-in`,
    { username: email, password },
    { headers: { 'X-XSRF-TOKEN': csrfToken(baseUrl) } },
  );
  const token = res.status === 200 ? res.json('accessToken') : null;
  if (!token) fail(`sign-in failed: ${res.status}`);
  return token;
}

