import { Link } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import { dashboardPath } from '../utils/session';
import StatusBadge from '../components/StatusBadge';
export default function DashboardSection({title}){const {user}=useAuth();return <section className="rounded-2xl border border-slate-200 bg-white p-6"><StatusBadge tone="pending">Coming in a later batch</StatusBadge><h1 className="mt-4 text-2xl font-bold">{title}</h1><p className="mt-2 text-slate-600">This section is reserved for upcoming functionality. No live ride data is displayed yet.</p><Link className="mt-5 inline-block font-semibold text-brand-dark" to={dashboardPath(user.role)}>Back to overview</Link></section>}
