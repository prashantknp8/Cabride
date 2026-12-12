import api from './axios';
export async function getDriverProfile(signal) {
  const {data} = await api.get('/api/drivers/me', {signal});
  if (!data?.id || !data?.status) throw new Error('Unexpected driver profile response');
  return data;
}
export async function getIncomingRequests(signal) {
  const {data} = await api.get('/api/ride-requests/incoming', {signal});
  if (!Array.isArray(data)) throw new Error('Unexpected incoming requests response');
  return data;
}

export async function updateDriverStatus(status) {
  if (!['AVAILABLE','OFFLINE'].includes(status)) throw new Error('Unsupported availability status');
  const {data} = await api.patch('/api/drivers/me/status', {status});
  if (!data?.id || !data?.status) throw new Error('Unexpected driver status response');
  return data;
}
