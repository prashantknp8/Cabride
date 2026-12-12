import {useState,useRef} from 'react';
import {updateDriverStatus,getDriverProfile} from '../api/driverApi';
export default function DriverAvailability({profile,onChange}) {
 const [busy,setBusy]=useState(false),[message,setMessage]=useState(''),[error,setError]=useState(false),[uncertain,setUncertain]=useState(false);
 const lock=useRef(false);
 const status=profile.status;
 const allowed=['AVAILABLE','OFFLINE'].includes(status);
 async function change(){
  if(lock.current||!allowed||uncertain)return;
  lock.current=true;setBusy(true);setMessage('');setError(false);
  try{const updated=await updateDriverStatus(status==='AVAILABLE'?'OFFLINE':'AVAILABLE');onChange(updated);setMessage('Availability updated.');}
  catch(e){setError(true);setMessage('Status change could not be confirmed. Checking current status…');try{onChange(await getDriverProfile());setMessage('Status change could not be confirmed. Current status refreshed.');}catch{setUncertain(true);setMessage('Unable to verify current status. Refresh the page before trying again.');}}
  finally{lock.current=false;setBusy(false);}
 }
 return <div className="mt-4 rounded-xl bg-white p-4 text-slate-900"><div className="flex flex-wrap items-center justify-between gap-3"><div><p className="font-semibold">{status==='AVAILABLE'?'Online':status==='OFFLINE'?'Offline':status.replaceAll('_',' ')}</p><p className="text-sm text-slate-600">{allowed?'Control whether you are available for new rides.':'Availability is locked for your current status.'}</p></div><button type="button" disabled={!allowed||busy||uncertain} onClick={change} className="rounded-xl bg-emerald-700 px-4 py-3 font-semibold text-white disabled:opacity-50">{busy?'Updating…':status==='AVAILABLE'?'Go offline':status==='OFFLINE'?'Go online':'Unavailable'}</button></div>{message&&<p role={error?'alert':'status'} className={'mt-3 text-sm '+(error?'text-red-700':'text-emerald-700')}>{message}</p>}</div>;
}
