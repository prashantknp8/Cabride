import BookingControls from '../../components/BookingControls.jsx';
import { useState, useEffect, useRef } from 'react';
import { LocateFixed, MapPin, ArrowLeftRight } from 'lucide-react';
import LocationSearch, {reverseLocation} from '../../components/maps/LocationSearch.jsx';
import RideMap from '../../components/maps/RideMap.jsx';
const valid=p=>Array.isArray(p)&&p.length===2&&p.every(Number.isFinite)&&Math.abs(p[0])<=90&&Math.abs(p[1])<=180;
const button='rounded-xl border border-slate-200 px-3 py-2 text-sm font-semibold disabled:opacity-50';
export default function BookingPage(){
  const [points,setPoints]=useState({pickup:null,destination:null});
  const [labels,setLabels]=useState({pickup:'',destination:''});
  const [drafts,setDrafts]=useState({pickup:false,destination:false});
  const [mode,setMode]=useState('pickup');
  const [busy,setBusy]=useState(false);
  const [error,setError]=useState('');
  const mounted=useRef(false), generation=useRef(0);
  useEffect(()=>{mounted.current=true;return ()=>{mounted.current=false;generation.current++;}},[]);
  function change(key,point,label=''){generation.current++;setBusy(false);if(!valid(point)){setError('Invalid coordinates. Select a location within the map bounds.');return;}setError('');setPoints(prev=>({...prev,[key]:point}));setLabels(prev=>({...prev,[key]:label}));setDrafts(prev=>({...prev,[key]:false}));}
  useEffect(()=>{const controller=new AbortController();for(const key of ['pickup','destination']){if(points[key]&&!labels[key]&&!drafts[key])reverseLocation(points[key],controller.signal).then(label=>{if(label&&!controller.signal.aborted)setLabels(prev=>({...prev,[key]:label}));}).catch(()=>{});}return()=>controller.abort();},[points,labels,drafts]);
  function select(point){change(mode,point);if(mode==='pickup'&&!points.destination)setMode('destination');}
  function locate(){
    setError('');
    if(!navigator.geolocation){setError('Location is unavailable. Use localhost or HTTPS.');return;}
    const request=++generation.current;setBusy(true);
    navigator.geolocation.getCurrentPosition(({coords})=>{
      if(!mounted.current||request!==generation.current)return;
      change('pickup',[coords.latitude,coords.longitude]);setMode('destination');
    },err=>{
      if(!mounted.current||request!==generation.current)return;
      setError(err.code===1?'Location permission denied. Select pickup on the map.':err.code===3?'Location request timed out. Please try again.':'Unable to determine your location.');setBusy(false);
    },{enableHighAccuracy:false,timeout:15000,maximumAge:0});
  }
  function reset(){generation.current++;setBusy(false);setPoints({pickup:null,destination:null});setLabels({pickup:'',destination:''});setDrafts({pickup:false,destination:false});setMode('pickup');setError('');}
  const same=points.pickup&&points.destination&&Math.abs(points.pickup[0]-points.destination[0])<0.000001&&Math.abs(points.pickup[1]-points.destination[1])<0.000001;
  const ready=valid(points.pickup)&&valid(points.destination)&&!same&&!drafts.pickup&&!drafts.destination;
  return <section className="space-y-6">
    <div><p className="text-sm font-semibold text-emerald-700">Passenger workspace</p><h1 className="text-3xl font-bold text-slate-900">Book a ride</h1><p className="mt-2 text-slate-600">Search for your pickup and destination, or choose them on the map.</p></div>
    <div className="grid gap-5 lg:grid-cols-[minmax(0,1fr)_320px]">
      <div className="min-w-0 rounded-2xl border border-slate-200 bg-white p-3 shadow-sm"><RideMap {...points} onSelect={select} onChange={change}/><p className="px-2 pt-3 text-sm text-slate-600">Click the map to select {mode}. Drag either marker to refine its location.</p></div>
      <aside className="space-y-4 rounded-2xl border border-slate-200 bg-white p-5 shadow-sm"><h2 className="flex items-center gap-2 font-bold text-slate-900"><MapPin size={20} className="text-emerald-700"/>Journey locations</h2>
      {['pickup','destination'].map(key=><div key={key} className="space-y-2"><LocationSearch name={key} point={points[key]} label={labels[key]} onEdit={key=>{generation.current++;setBusy(false);setDrafts(prev=>({...prev,[key]:true}));}} onSelect={(key,point,label)=>{change(key,point,label);if(key==='pickup')setMode('destination');}}/><button type="button" key={key} aria-pressed={mode===key} onClick={()=>setMode(key)} className={`w-full rounded-xl border p-3 text-left ${mode===key?'border-emerald-600 bg-emerald-50':'border-slate-200'}`}><span className={`font-semibold ${key==='pickup'?'text-emerald-700':'text-red-700'}`}>{key==='pickup'?'Pickup':'Destination'}</span><span className="mt-1 block text-sm text-slate-600">{points[key]?points[key].map(n=>n.toFixed(5)).join(', '):'Select on map'}</span></button></div>)}
      <button type="button" disabled={busy} onClick={locate} className="flex w-full items-center justify-center gap-2 rounded-xl bg-emerald-700 px-4 py-3 text-sm font-semibold text-white disabled:opacity-50"><LocateFixed size={18}/>{busy?'Locating…':'Use my location as pickup'}</button>
      <div className="flex gap-2"><button type="button" className={button} disabled={!ready} onClick={()=>{generation.current++;setBusy(false);setPoints(p=>({pickup:p.destination,destination:p.pickup}));setLabels(p=>({pickup:p.destination,destination:p.pickup}));setError('');}}><ArrowLeftRight size={16} className="mr-1 inline"/>Swap</button><button type="button" className={button} onClick={reset}>Clear</button></div>
      <p className="text-xs text-slate-500">Search and reverse lookup use Photon / OpenStreetMap. Select a suggestion to confirm your location.</p><div aria-live="polite">{error&&<p className="text-sm text-red-700">{error}</p>}{same&&<p className="text-sm text-red-700">Pickup and destination must differ.</p>}{ready&&<p className="text-sm font-semibold text-emerald-700">Locations selected successfully.</p>}</div><BookingControls points={points} ready={ready}/></aside>
    </div>
  </section>;
}
