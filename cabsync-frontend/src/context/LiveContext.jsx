import {createContext,useContext,useEffect,useRef,useState} from 'react';
import {Client} from '@stomp/stompjs';
import {useAuth} from './AuthContext';
const Context=createContext(null);
const labels={PROPOSAL_CREATED:'Route change proposed',CONSENT_REQUESTED:'Your approval is needed for a route change',PROPOSAL_APPROVED:'Route change approved',PROPOSAL_REJECTED:'Route change rejected',PROPOSAL_EXPIRED:'Route change expired',PROPOSAL_SUPERSEDED:'Route proposal replaced',ROUTE_VERSION_CHANGED:'Your ride route has changed',FARE_UPDATED:'Your fare breakdown has been updated',BOOKING_CONFIRMED:'Booking confirmed'};
export function LiveProvider({children}){
 const {user}=useAuth(), token=user?.token, exp=user?.exp;
 const client=useRef(null), seen=useRef(new Set());
 const [status,setStatus]=useState("offline"),[connected,setConnected]=useState(false),[revision,setRevision]=useState(0),[notice,setNotice]=useState(''),[locations,setLocations]=useState({}),[events,setEvents]=useState([]);
 useEffect(()=>{
  setConnected(false);setNotice('');setEvents([]);setLocations({});seen.current.clear();setStatus('offline');if(!token||user?.role==='ADMIN')return;
  const expired=()=>Date.now()>=exp*1000;
  const logout=()=>window.dispatchEvent(new Event('cabsync:logout'));
  if(expired()){logout();return;}
  setStatus('connecting');
  let active=true;
  const c=new Client({brokerURL:import.meta.env.VITE_WS_URL||'ws://localhost:8080/ws',connectHeaders:{Authorization:`Bearer ${token}`},connectionTimeout:10000,reconnectDelay:3000,heartbeatIncoming:10000,heartbeatOutgoing:10000});client.current=c;
  c.beforeConnect=()=>{if(!active||expired()){void c.deactivate();if(active)logout();return;}setStatus("connecting");};
  c.onConnect=()=>{if(!active||expired()){void c.deactivate();if(active)logout();return;}
   c.subscribe('/user/queue/events',m=>{if(!active)return;try{const e=JSON.parse(m.body);if(!e.eventId||seen.current.has(e.eventId))return;seen.current.add(e.eventId);if(seen.current.size>256)seen.current.delete(seen.current.values().next().value);setNotice(labels[e.type]||String(e.type).replaceAll('_',' ').toLowerCase());setEvents(old=>[{...e,label:labels[e.type]||String(e.type).replaceAll('_',' ').toLowerCase()},...old].slice(0,20));setRevision(v=>v+1);}catch{}});
   c.subscribe('/user/queue/location',m=>{if(!active)return;try{const p=JSON.parse(m.body);if(p.rideId&&Number.isFinite(p.timestamp))setLocations(old=>old[p.rideId]?.timestamp>=p.timestamp?old:{...old,[p.rideId]:p});}catch{}});
   setStatus("connected");setConnected(true);setRevision(v=>v+1);
  };c.onWebSocketClose=()=>{if(active){setConnected(false);setLocations({});setStatus(navigator.onLine?"reconnecting":"offline");if(expired())logout();}};c.onStompError=()=>{if(active){setConnected(false);setStatus("reconnecting");if(expired())logout();}};
  const offline=()=>{if(active){setConnected(false);setLocations({});setStatus("offline");}};
  const online=()=>{if(active&&!expired()&&!c.connected)setStatus("reconnecting");};
  window.addEventListener("offline",offline);window.addEventListener("online",online);c.activate();
  return()=>{active=false;window.removeEventListener("offline",offline);window.removeEventListener("online",online);client.current=null;void c.deactivate();};
 },[token,exp,user?.role]);
 function publish(rideId,p){const c=client.current;if(!c?.connected||Date.now()>=exp*1000||!navigator.onLine)return false;try{c.publish({destination:`/app/rides/${rideId}/location`,body:JSON.stringify(p)});return true;}catch{return false;}}
 return <Context.Provider value={{status,connected,revision,notice,events,locations,publish}}>{children}</Context.Provider>;
}
export const useLive=()=>useContext(Context);
export function useLifecycleRefresh(setRevision){const {revision}=useLive();useEffect(()=>{setRevision(v=>v+1);},[revision,setRevision]);}
