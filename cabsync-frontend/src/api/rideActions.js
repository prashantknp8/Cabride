import api from './axios';
export const acceptRequest = id => api.post(`/api/ride-requests/${id}/accept`);
export const confirmRequest = id => api.post(`/api/ride-requests/${id}/confirm`);
export const startRide = id => api.post(`/api/rides/${id}/start`);
export const cancelRide = id => api.post(`/api/rides/${id}/cancel`);
export const completeRide = id => api.post(`/api/rides/${id}/complete`);
export const updateStop = (ride,stop,status) => api.patch(`/api/rides/${ride}/stops/${stop}`,{status});
export async function getStops(id,signal){const {data}=await api.get(`/api/rides/${id}/stops`,{signal}); if(!Array.isArray(data)) throw new Error('Unexpected stops response'); return data.sort((a,b)=>a.sequence-b.sequence);}
