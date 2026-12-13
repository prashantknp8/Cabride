import {useEffect,useRef,useState} from 'react';
import {MapContainer,TileLayer,Marker,useMap} from 'react-leaflet';
import L from 'leaflet';
import 'leaflet/dist/leaflet.css';
import {useLive} from '../context/LiveContext';
import api from '../api/axios';
const icon=L.divIcon({className:'',html:'<div style="background:#047857;color:white;border-radius:50%;padding:6px">CAB</div>',iconSize:[40,30]});
function Follow({point}){const map=useMap();useEffect(()=>{map.setView(point,15);},[map,point[0],point[1]]);return null;}
export default function LiveTracking({rideId,driver}){
 const live=useLive(),latest=useRef(live);latest.current=live;
 const [sharing,setSharing]=useState(false),[error,setError]=useState(''),[cached,setCached]=useState(null),[now,setNow]=useState(Date.now());
 useEffect(()=>{setCached(null);if(!driver&&live.connected){const c=new AbortController();api.get(`/api/rides/${rideId}/location`,{signal:c.signal}).then(r=>{if(!c.signal.aborted)setCached(r.data||null);}).catch(()=>{});return()=>c.abort();}},[rideId,driver,live.connected]);
 useEffect(()=>{const t=setInterval(()=>setNow(Date.now()),1000);return()=>clearInterval(t);},[]);
 useEffect(()=>{if(!sharing||!driver||!live.connected)return;if(!navigator.geolocation){setError('GPS unavailable');setSharing(false);return;}let last=0,active=true;const id=navigator.geolocation.watchPosition(p=>{if(!active||Date.now()-last<2000)return;const {latitude,longitude,accuracy,speed,heading}=p.coords;if(latest.current.publish(rideId,{latitude,longitude,accuracy,speed,heading,timestamp:Math.trunc(p.timestamp)}))last=Date.now();},e=>{if(!active)return;setError(e.message);setSharing(false);},{enableHighAccuracy:true,maximumAge:0,timeout:15000});return()=>{active=false;navigator.geolocation.clearWatch(id);};},[sharing,driver,rideId,live.connected]);
 const incoming=live.locations[rideId],p=(incoming?.timestamp??0)>=(cached?.timestamp??0)?incoming:cached;
 const valid=live.connected&&p&&Number.isFinite(p.latitude)&&Number.isFinite(p.longitude)&&now-p.timestamp<60000&&p.timestamp<=now+10000;
 return <section className="rounded-xl border border-emerald-200 p-3 space-y-2"><h3 className="font-semibold">Live GPS tracking</h3>{driver?<><button className="rounded-xl bg-emerald-700 px-4 py-2 text-white" disabled={!sharing&&!live.connected} onClick={()=>{setError('');setSharing(v=>!v);}}>{sharing?'Stop GPS sharing':'Start GPS sharing'}</button><p>{sharing?(live.connected?'GPS sharing enabled':'Waiting for connection'):'GPS sharing off'}</p>{error&&<p role="alert">{error}</p>}</>:valid?<MapContainer center={[p.latitude,p.longitude]} zoom={15} className="h-64 rounded-xl" style={{zIndex:0}}><TileLayer url="https://tile.openstreetmap.org/{z}/{x}/{y}.png" attribution="© OpenStreetMap contributors"/><Marker icon={icon} position={[p.latitude,p.longitude]}/><Follow point={[p.latitude,p.longitude]}/></MapContainer>:<p>Waiting for a recent cab location.</p>}</section>;
}
