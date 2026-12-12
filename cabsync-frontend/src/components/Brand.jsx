import { CarFront } from 'lucide-react';
import { Link } from 'react-router-dom';
export default function Brand() { return <Link to="/" className="inline-flex items-center gap-3 text-2xl font-bold tracking-tight"><span className="rounded-xl bg-brand-dark p-2 text-white"><CarFront aria-hidden="true" /></span><span>Cab<span className="text-brand-dark">Sync</span></span></Link>; }
