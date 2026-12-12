import api from './axios';
export async function getHistory(signal) {
  const {data} = await api.get('/api/rides/history', {signal});
  if (!Array.isArray(data)) throw new Error('Unexpected history response');
  return data;
}
