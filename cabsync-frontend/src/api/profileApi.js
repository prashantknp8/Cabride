import api from './axios';
export async function getUserProfile(signal) { return (await api.get('/api/users/me', {signal})).data; }
export async function updateUserProfile(body) { return (await api.put('/api/users/me', body)).data; }
export async function registerDriver(body) { return (await api.post('/api/drivers', body)).data; }
