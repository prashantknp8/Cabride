import axios from 'axios';
export const api = axios.create({ baseURL: import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080', timeout: 15000, headers: { Accept: 'application/json' } });
export default api;

api.interceptors.request.use(config => {
  const token = sessionStorage.getItem('cabsync.accessToken');
  if (token && !config.url?.startsWith('/api/auth/')) config.headers.Authorization = `Bearer ${token}`;
  return config;
});
api.interceptors.response.use(response => response, error => {
  if (error.response?.status === 401 && !error.config?.url?.startsWith('/api/auth/')) {
    sessionStorage.removeItem('cabsync.accessToken');
    window.dispatchEvent(new Event('cabsync:logout'));
  }
  return Promise.reject(error);
});
