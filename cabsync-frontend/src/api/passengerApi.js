import api from './axios';
async function list(path, signal) {
  const { data } = await api.get(path, { signal });
  if (!Array.isArray(data)) throw new Error('Unexpected response from ride service.');
  return data;
}
export const getMyRequests = signal => list('/api/ride-requests/me', signal);
export const getActiveRides = signal => list('/api/rides/active', signal);
export const getPendingProposals = signal => list('/api/route-change-proposals/pending', signal);
