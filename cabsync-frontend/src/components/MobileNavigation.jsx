import { useState } from 'react';
import { Menu } from 'lucide-react';
import Sidebar from './Sidebar';
export default function MobileNavigation({role}){const [open,setOpen]=useState(false);return <div className="border-b border-slate-200 bg-white p-3 md:hidden"><button type="button" aria-expanded={open} aria-controls="mobile-dashboard-nav" onClick={()=>setOpen(v=>!v)} className="flex items-center gap-2 rounded-lg px-3 py-2 font-medium"><Menu size={20}/>Dashboard menu</button><div id="mobile-dashboard-nav" hidden={!open}><Sidebar role={role} onNavigate={()=>setOpen(false)}/></div></div>}
