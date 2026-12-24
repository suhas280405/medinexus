import axios from 'axios';

const baseURL = import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080';
let csrfRequest;
export function resetCsrf() { csrfRequest = undefined; }
async function csrf() {
  csrfRequest ||= axios.get(`${baseURL}/auth/csrf`, { withCredentials: true })
    .then(response => response.data.token).catch(error => { resetCsrf(); throw error; });
  return csrfRequest;
}
const api = axios.create({ baseURL, withCredentials: true, headers: { 'Content-Type': 'application/json' } });
api.interceptors.request.use(async config => {
  // Identity is supplied exclusively by the HttpOnly session cookie.
  delete config.headers['X-User-Id'];
  if (!['get', 'head', 'options'].includes((config.method || 'get').toLowerCase())) {
    config.headers['X-CSRF-TOKEN'] = await csrf();
  }
  return config;
});
api.interceptors.response.use(response => response, error => {
  if (error.response?.status === 401 && !error.config?.url?.startsWith('/auth/')) {
    window.dispatchEvent(new Event('session-expired'));
  }
  if (error.response?.status === 403) resetCsrf();
  return Promise.reject(error);
});
// Compatibility for the reports/admin screens while preserving fetch's Response API.
export async function apiFetch(url, options = {}) {
  const headers = { ...options.headers };
  if (!['GET', 'HEAD', 'OPTIONS'].includes((options.method || 'GET').toUpperCase())) {
    headers['X-CSRF-TOKEN'] = await csrf();
  }
  const response = await fetch(url, { ...options, credentials: 'include', headers });
  if (response.status === 401) window.dispatchEvent(new Event('session-expired'));
  return response;
}
export default api;
