import {useLifecycleRefresh} from '../../context/LiveContext';
import {ConsentPanel} from '../../components/FareAndConsent.jsx';
import { useEffect, useState } from 'react';
import { Link } from 'react-router-dom';
import { CarFront, CalendarDays, ShieldCheck, ArrowRight, RefreshCw, MapPin } from 'lucide-react';
import { getMyRequests, getActiveRides, getPendingProposals } from '../../api/passengerApi';
import StatCard from '../../components/StatCard';
import StatusBadge from '../../components/StatusBadge';
const sources = { requests: getMyRequests, rides: getActiveRides, proposals: getPendingProposals };
const initial = () => Object.fromEntries(Object.keys(sources).map(key => [key, { loading: true, items: null, error: null }]));
const label = value => String(value ?? 'Unknown').replaceAll('_', ' ');
const point = (lat, lon) => Number.isFinite(lat) && Number.isFinite(lon) ? `${lat.toFixed(4)}, ${lon.toFixed(4)}` : 'Location unavailable';
function Panel({ title, state, empty, children }) {
  return <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6"><h2 className="text-lg font-bold">{title}</h2><div className="mt-4" aria-live="polite">{state.loading ? <p className="text-sm text-slate-500">Loading…</p> : state.error ? <p role="alert" className="rounded-xl bg-red-50 p-3 text-sm text-red-800">{state.error} Use Refresh to retry.</p> : !state.items?.length ? <p className="rounded-xl bg-slate-50 p-4 text-sm text-slate-600">{empty}</p> : children}</div></section>;
}
export default function PassengerDashboard() {
  const [data, setData] = useState(initial);
  const [revision, setRevision] = useState(0);useLifecycleRefresh(setRevision);
  useEffect(() => {
    const controller = new AbortController();

    for (const [key, load] of Object.entries(sources)) {
      load(controller.signal).then(items => {
        if (!controller.signal.aborted) setData(prev => ({ ...prev, [key]: { items, loading: false, error: null } }));
      }).catch(error => {
        if (!controller.signal.aborted) setData(prev => ({ ...prev, [key]: { items: null, loading: false, error: error.response?.status === 403 ? 'Access denied.' : 'Unable to load data from the ride service.' } }));
      });
    }
    return () => controller.abort();
  }, [revision]);
  const stats = [['Ride requests', 'requests', CalendarDays], ['Active rides', 'rides', CarFront], ['Pending approvals', 'proposals', ShieldCheck]];
  const recent = [...(data.requests.items ?? [])].sort((a,b) => String(b.createdAt ?? '').localeCompare(String(a.createdAt ?? ''))).slice(0,5);
  return <div className="space-y-6">
    <div className="flex flex-wrap items-center justify-between gap-4"><div><StatusBadge tone="active">Passenger workspace</StatusBadge><h1 className="mt-3 text-3xl font-bold tracking-tight">Your journeys</h1><p className="mt-2 text-slate-600">Plan your next ride and stay in sync with your trips.</p></div><button type="button" onClick={() => setRevision(v => v+1)} className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-semibold"><RefreshCw size={16}/> Refresh</button></div>
    <section className="rounded-2xl bg-brand-deep p-6 text-white sm:p-8"><p className="text-sm font-semibold text-emerald-200">Travel together, travel smarter</p><h2 className="mt-2 text-3xl font-bold">Where are you headed?</h2><p className="mt-2 text-emerald-100">Share your journey and split the fare with CabSync.</p><Link to="/passenger/book" className="mt-5 inline-flex items-center gap-2 rounded-xl bg-white px-5 py-3 font-semibold text-brand-deep">Booking workspace <ArrowRight size={18}/></Link><p className="mt-3 text-xs text-emerald-100">Choose your locations and request a ride.</p></section>
    <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">{stats.map(([title,key,Icon]) => <StatCard key={key} label={title} icon={Icon} value={data[key].items?.length ?? '—'} detail={data[key].loading ? 'Loading…' : data[key].error ? 'Unavailable' : 'From your account'}/>)}</div>
    <div className="grid gap-5 xl:grid-cols-2"><Panel title="Active rides" state={data.rides} empty="No active rides right now.">{data.rides.items?.map(ride => <article key={ride.id} className="mb-3 rounded-xl border border-slate-200 p-4"><div className="flex flex-wrap items-center justify-between gap-2"><span className="font-semibold">{label(ride.rideType)} ride</span><StatusBadge tone="active">{label(ride.status)}</StatusBadge></div><div className="mt-3 space-y-2 text-sm text-slate-600"><p className="flex gap-2"><MapPin size={16}/> Pickup: {point(ride.pickupLatitude,ride.pickupLongitude)}</p><p className="flex gap-2"><MapPin size={16}/> Destination: {point(ride.destinationLatitude,ride.destinationLongitude)}</p><p>Available seats: {ride.availableSeats ?? '—'}</p></div></article>)}</Panel>
    <Panel title="Route change approvals" state={data.proposals} empty="You're all caught up. No pending approvals.">{data.proposals.items?.map(p => <article key={p.proposalId} className="mb-3 rounded-xl border border-amber-200 bg-amber-50 p-4"><StatusBadge tone="pending">{label(p.status)}</StatusBadge><p className="mt-2 text-sm font-semibold">Route update requested</p><p className="mt-1 text-sm text-slate-700">{p.message || 'A proposed route change needs your attention.'}</p><p className="mt-2 text-xs text-slate-600">Expires (server time): {p.expiresAt?.replace('T',' ') ?? 'Unknown'}</p><ConsentPanel id={p.proposalId} onDone={()=>setRevision(v=>v+1)}/></article>)}</Panel></div>
    <Panel title="Recent ride requests" state={data.requests} empty="You haven't requested a ride yet."><div className="divide-y divide-slate-100">{recent.map(r => <article key={r.id} className="flex flex-wrap items-center justify-between gap-3 py-4"><div><p className="text-sm font-semibold">{point(r.pickupLat,r.pickupLon)} → {point(r.destinationLat,r.destinationLon)}</p><p className="mt-1 text-xs text-slate-500">{r.createdAt?.replace('T',' ') ?? 'Date unavailable'}</p></div><StatusBadge>{label(r.status)}</StatusBadge></article>)}</div></Panel>
  </div>;
}
