export function errorMessage(error, fallback = 'Request failed. Check server state before retrying.') {
  const status = error?.response?.status;
  const messages = {
    400: 'Invalid request. Check the details and try again.',
    401: 'Authentication failed. Sign in again if your session expired.',
    403: 'You are not authorized to perform this action.',
    404: 'The requested resource was not found.',
    409: 'Ride state changed. Refresh before retrying.',
    429: 'Too many requests. Try again shortly.',
    503: 'Service temporarily unavailable. Check server state before retrying.'
  };
  if (status >= 500) return messages[status] || 'Server error. Check server state before retrying.';
  const data = error?.response?.data;
  if (typeof data?.message === 'string' && data.message.trim()) return data.message;
  if (status) return messages[status] || fallback;
  if (error?.code === 'ECONNABORTED' || error?.code === 'ETIMEDOUT') return 'Request timed out. Check server state before retrying.';
  if (error?.code === 'ERR_NETWORK') return 'Cannot reach CabSync. Check your connection and API gateway.';
  return fallback;
}
