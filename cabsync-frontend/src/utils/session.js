export const KEY = 'cabsync.accessToken';
export function readSession(token) {
  try {
    const part = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/');
    const claims = JSON.parse(new TextDecoder().decode(Uint8Array.from(atob(part), c => c.charCodeAt(0))));
    if (!claims.userId || !claims.sub || !Number.isFinite(claims.exp) || claims.exp * 1000 <= Date.now() || !['CUSTOMER','DRIVER','ADMIN'].includes(claims.role)) return null;
    return { token, ...claims };
  } catch { return null; }
}
export const dashboardPath = role => role === 'ADMIN' ? '/admin' : role === 'DRIVER' ? '/driver' : '/passenger';
