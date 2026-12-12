import {useEffect,useState} from 'react';
import {Link} from 'react-router-dom';
import {getDriverProfile} from '../../api/driverApi';
import DriverAvailability from '../../components/DriverAvailability';
export default function AvailabilityPage(){
 const [profile,setProfile]=useState(null),[loading,setLoading]=useState(true),[error,setError]=useState(''),[revision,setRevision]=useState(0);
 useEffect(()=>{const c=new AbortController();setLoading(true);setError('');setProfile(null);getDriverProfile(c.signal).then(p=>{if(!c.signal.aborted)setProfile(p);}).catch(e=>{if(!c.signal.aborted)setError(e.response?.status===404?'Driver profile unavailable. Check your profile and gateway configuration.':'Unable to load driver availability.');}).finally(()=>{if(!c.signal.aborted)setLoading(false);});return()=>c.abort();},[revision]);
 return <div className="space-y-6"><h1 className="text-3xl font-bold">Availability</h1><section className="rounded-2xl bg-brand-deep p-6 text-white"><h2 className="text-xl font-bold">Manage your driving status</h2>{loading?<p role="status" className="mt-4">Loading…</p>:error?<div className="mt-4"><p role="alert">{error}</p><button className="mt-3 underline" onClick={()=>setRevision(v=>v+1)}>Retry</button><Link className="ml-4 underline" to="/driver/profile">Profile</Link></div>:profile?<DriverAvailability profile={profile} onChange={setProfile}/>:null}</section><Link className="font-semibold text-emerald-700" to="/driver">Back to dashboard</Link></div>;
}
