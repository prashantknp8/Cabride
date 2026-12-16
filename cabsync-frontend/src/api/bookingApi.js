import api from './axios';
const body = async promise => (await promise).data;
export const createRequest = (points, rideType = "SOLO") => body(api.post('/api/ride-requests',{pickupLat:points.pickup[0],pickupLon:points.pickup[1],destinationLat:points.destination[0],destinationLon:points.destination[1],rideType}));
export const matches = id => body(api.get(`/api/ride-requests/${id}/matches`));
export const join = (id,rideId) => body(api.post(`/api/ride-requests/${id}/shared-booking`,null,{params:{rideId}}));
export const proposal = id => body(api.get(`/api/route-change-proposals/${id}`));
export const preview = id => body(api.get(`/api/route-change-proposals/${id}/preview`));
export const farePreview = id => body(api.get(`/api/route-change-proposals/${id}/fare-preview`));
export const consent = (id,approved) => body(api.post(`/api/route-change-proposals/${id}/consent`,{approved}));
export const fare = (ride,id) => body(api.get(`/api/rides/${ride}/bookings/${id}/fare`));
export const message = e => e.response?.data?.message || 'Request could not be confirmed. Check server state before retrying.';
export function distanceKm(a,b){const rad=x=>x*Math.PI/180;const h=Math.sin(rad(b[0]-a[0])/2)**2+Math.cos(rad(a[0]))*Math.cos(rad(b[0]))*Math.sin(rad(b[1]-a[1])/2)**2;return 6371*2*Math.asin(Math.sqrt(Math.min(1,Math.max(0,h))));}

export const cancelProposal = id => body(api.post(`/api/route-change-proposals/${id}/cancel`));
