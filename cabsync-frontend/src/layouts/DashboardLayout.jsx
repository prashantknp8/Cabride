import { Outlet } from 'react-router-dom';
import { useAuth } from '../context/AuthContext';
import DashboardHeader from '../components/DashboardHeader';
import Sidebar from '../components/Sidebar';
import MobileNavigation from '../components/MobileNavigation';
export default function DashboardLayout(){const {user}=useAuth();return <div className="min-h-screen bg-surface"><DashboardHeader/><MobileNavigation role={user.role}/><div className="flex min-h-[calc(100vh-81px)]"><aside className="hidden w-64 shrink-0 border-r border-slate-200 bg-white p-4 md:block"><p className="mb-4 px-4 text-xs font-bold uppercase tracking-widest text-slate-400">{user.role==='DRIVER'?'Driver':'Passenger'} workspace</p><Sidebar role={user.role}/></aside><main className="min-w-0 flex-1 p-4 sm:p-6 lg:p-8"><div className="mx-auto max-w-6xl"><Outlet/></div></main></div></div>}
