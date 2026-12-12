import { NavLink } from 'react-router-dom';
import { dashboardNav } from '../routes/dashboardNav';
import { dashboardPath } from '../utils/session';
export default function Sidebar({role,onNavigate}) {
 const base=dashboardPath(role);
 return <nav aria-label="Dashboard navigation" className="space-y-1">{dashboardNav(role).map(([path,label,Icon])=><NavLink key={label} end={!path} to={path?`${base}/${path}`:base} onClick={onNavigate} className={({isActive})=>`flex items-center gap-3 rounded-xl px-4 py-3 text-sm font-medium ${isActive?'bg-emerald-50 text-brand-dark':'text-slate-600 hover:bg-slate-100'}`}><Icon size={19} aria-hidden="true"/>{label}</NavLink>)}</nav>;
}
