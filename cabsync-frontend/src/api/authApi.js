import api from './axios';
export const login = async (body) => (await api.post('/api/auth/login', body)).data.data;
export const register = async (body) => (await api.post('/api/auth/register', body)).data.data;
