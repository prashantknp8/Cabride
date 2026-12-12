import { createContext, useContext, useEffect, useState } from 'react';
import { login } from '../api/authApi';
import { KEY, readSession } from '../utils/session';
const AuthContext = createContext(null);
export function AuthProvider({children}) {
  const [user, setUser] = useState(() => readSession(sessionStorage.getItem(KEY)));
  function logout() { sessionStorage.removeItem(KEY); setUser(null); }
  async function signIn(body) {
    const result = await login(body);
    const session = readSession(result.accessToken);
    if (!session) throw new Error('Unsupported account role or invalid session.');
    sessionStorage.setItem(KEY, session.token); setUser(session); return session;
  }
  useEffect(() => {
    window.addEventListener('cabsync:logout', logout);
    return () => window.removeEventListener('cabsync:logout', logout);
  }, []);
  useEffect(() => {
    if (!user) { sessionStorage.removeItem(KEY); return; }
    const timer = setTimeout(logout, Math.min(2147483647, Math.max(0,user.exp * 1000 - Date.now())));
    return () => clearTimeout(timer);
  }, [user]);
  return <AuthContext.Provider value={{user, signIn, logout}}>{children}</AuthContext.Provider>;
}
export const useAuth = () => useContext(AuthContext);
