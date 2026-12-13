import {useLifecycleRefresh} from '../../context/LiveContext';
import {useEffect, useState} from 'react';
import {Link} from 'react-router-dom';
import {CarFront, Inbox, Star, History, RefreshCw, ArrowRight} from 'lucide-react';
import {getDriverProfile, getIncomingRequests} from '../../api/driverApi';
import {getActiveRides} from '../../api/passengerApi';
import DriverAvailability from '../../components/DriverAvailability';
import StatCard from '../../components/StatCard';
import StatusBadge from '../../components/StatusBadge';
const waiting = () => ({loading:true, data:null, error:null});
const initial = () => ({profile:waiting(), requests:waiting(), rides:waiting()});
const label = value => String(value ?? 'Unknown').replaceAll('_',' ');
const point = (lat,lon) => Number.isFinite(lat) && Number.isFinite(lon) ? `${lat.toFixed(4)}, ${lon.toFixed(4)}` : 'Location unavailable';
const errorText = error => error.response?.status === 403 ? 'Access denied.' : 'Unable to load data. Check the gateway and services, then refresh.';
function Panel({title,state,empty,children}) {
  return <section className="rounded-2xl border border-slate-200 bg-white p-5 sm:p-6"><h2 className="text-lg font-bold">{title}</h2><div className="mt-4" aria-live="polite">{state.loading ? <p className="text-sm text-slate-500">Loading…</p> : state.error ? <p role="alert" className="rounded-xl bg-red-50 p-3 text-sm text-red-800">{state.error}</p> : !state.data?.length ? <p className="rounded-xl bg-slate-50 p-4 text-sm text-slate-600">{empty}</p> : children}</div></section>;
}
export default function DriverDashboard(){
  const [state,setState] = useState(initial);
  const [revision,setRevision] = useState(0);useLifecycleRefresh(setRevision);
  useEffect(()=>{
    const controller = new AbortController();
    const signal = controller.signal;

    const update = (key,value) => {if(!signal.aborted) setState(prev=>({...prev,[key]:{loading:false,data:null,error:null,...value}}));};
    async function load(){
      try {
        const profile = await getDriverProfile(signal);
        if(signal.aborted) return;
        update('profile',{data:profile});
      } catch(error){
        if(signal.aborted) return;
        update('profile',{error:error.response?.status===404 ? 'Driver profile not found. If your gateway route is configured, complete driver onboarding first.' : errorText(error)});
        for(const key of ['requests','rides']) update(key,{error:'Driver profile required before loading this section.'});
        return;
      }
      for(const [key,fetcher] of [['requests',getIncomingRequests],['rides',getActiveRides]]) {
        fetcher(signal).then(data=>update(key,{data})).catch(error=>update(key,{error:errorText(error)}));
      }
    }
    load();
    return ()=>controller.abort();
  },[revision]);
  const profile=state.profile.data;
  const status=profile?.status;
  const stats=[['Incoming requests',state.requests.data?.length,Inbox,state.requests,'Up to 100 open requests'],['Active rides',state.rides.data?.length,CarFront,state.rides,'Assigned active rides'],['Total rides',profile?.totalRides,History,state.profile,'Driver service total'],['Rating',profile?.rating,Star,state.profile,'Driver service rating']];
  return <div className="space-y-6">
    <div className="flex flex-wrap items-center justify-between gap-4"><div><StatusBadge tone="active">Driver workspace</StatusBadge><h1 className="mt-3 text-3xl font-bold tracking-tight">Your driving dashboard</h1><p className="mt-2 text-slate-600">Manage your journeys and stay in sync with passengers.</p></div><button type="button" onClick={()=>setRevision(v=>v+1)} className="inline-flex items-center gap-2 rounded-xl border border-slate-200 bg-white px-4 py-2 text-sm font-semibold"><RefreshCw size={16}/> Refresh</button></div>
    <section className="rounded-2xl bg-brand-deep p-6 text-white sm:p-8"><p className="text-sm font-semibold text-emerald-200">Driver availability</p><h2 className="mt-2 text-3xl font-bold">{state.profile.loading?'Loading profile…':status?label(status):'Profile unavailable'}</h2>{state.profile.error?<p role="alert" className="mt-3 text-emerald-100">{state.profile.error}</p>:profile?<p className="mt-3 text-emerald-100">Vehicle capacity: {profile.vehicleCapacity ?? '—'} seats</p>:null}<Link to="/driver/profile" className="mt-5 inline-flex items-center gap-2 rounded-xl bg-white px-5 py-3 font-semibold text-brand-deep">Profile workspace <ArrowRight size={18}/></Link>{profile&&<DriverAvailability profile={profile} onChange={data=>setState(prev=>({...prev,profile:{...prev.profile,data}}))}/>}</section>
    <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">{stats.map(([title,value,Icon,source,detail])=><StatCard key={title} label={title} value={value??'—'} icon={Icon} detail={source.loading?'Loading…':source.error?'Unavailable':detail}/>)}</div>
    <div className="grid gap-5 xl:grid-cols-2"><Panel title="Incoming requests" state={state.requests} empty="No open ride requests right now."><p className="mb-3 text-xs text-slate-500">Showing up to five of the returned open requests. These are not proximity-filtered or assigned to you.</p>{state.requests.data?.slice(0,5).map(r=><article key={r.id} className="mb-3 rounded-xl border border-slate-200 p-4"><StatusBadge tone="pending">Requested</StatusBadge><p className="mt-3 text-sm">Pickup: {point(r.pickupLat,r.pickupLon)}</p><p className="mt-2 text-sm">Destination: {point(r.destinationLat,r.destinationLon)}</p></article>)}<Link className="text-sm text-emerald-700" to="/driver/requests">Manage requests</Link></Panel>
    <Panel title="Active rides" state={state.rides} empty="No active rides assigned to you.">{state.rides.data?.map(r=><article key={r.id} className="mb-3 rounded-xl border border-slate-200 p-4"><div className="flex flex-wrap items-center justify-between gap-2"><span className="font-semibold">{label(r.rideType)} ride</span><StatusBadge tone="active">{label(r.status)}</StatusBadge></div><p className="mt-3 text-sm">Pickup: {point(r.pickupLatitude,r.pickupLongitude)}</p><p className="mt-2 text-sm">Destination: {point(r.destinationLatitude,r.destinationLongitude)}</p><p className="mt-2 text-sm">Available seats: {r.availableSeats??'—'}</p></article>)}<Link className="text-sm text-emerald-700" to="/driver/active">Manage active rides</Link></Panel></div>
  </div>;
}
