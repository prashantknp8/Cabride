import { Navigate, Outlet } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { dashboardPath } from '../utils/session';
export default function ProtectedRoute({role}) {
  const {user} = useAuth();
  if (!user) return <Navigate to="/login" replace/>;
  if (user.role !== role) return <Navigate to={dashboardPath(user.role)} replace/>;
  return <Outlet/>;
}
