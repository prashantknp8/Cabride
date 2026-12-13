import { useEffect } from 'react';
import L from 'leaflet';
import { MapContainer, TileLayer, Marker, Popup, useMap, useMapEvents } from 'react-leaflet';
import 'leaflet/dist/leaflet.css';
export const DEFAULT_CENTER = [26.4499, 80.3319];
const icons = Object.fromEntries([['pickup','#047857','P'],['destination','#dc2626','D']].map(([key,color,label])=>[key,L.divIcon({className:'',html:`<div style="background:${color};color:white;border:3px solid white;border-radius:50%;width:32px;height:32px;display:grid;place-items:center;font-weight:bold;box-shadow:0 2px 6px #0005">${label}</div>`,iconSize:[32,32],iconAnchor:[16,16]})]));
function MapActions({pickup,destination,onSelect}) {
  const map=useMap();
  useMapEvents({click:e=>onSelect([e.latlng.lat,e.latlng.lng])});
  useEffect(()=>{if(pickup&&destination) map.fitBounds([pickup,destination],{padding:[45,45],maxZoom:15}); else if(pickup||destination) map.setView(pickup||destination,15);},[map,pickup,destination]);
  return null;
}
export default function RideMap({pickup,destination,onSelect,onChange}) {
  return <MapContainer center={DEFAULT_CENTER} zoom={12} scrollWheelZoom={false} className="h-[360px] sm:h-[480px] w-full rounded-2xl" style={{zIndex:0}}>
    <TileLayer attribution='&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors' url="https://tile.openstreetmap.org/{z}/{x}/{y}.png" maxZoom={19}/>
    <MapActions pickup={pickup} destination={destination} onSelect={onSelect}/>
    {Object.entries({pickup,destination}).map(([key,point])=>point&&<Marker key={key} position={point} icon={icons[key]} draggable title={key} eventHandlers={{dragend:e=>{const p=e.target.getLatLng();onChange(key,[p.lat,p.lng]);}}}><Popup>{key==='pickup'?'Pickup':'Destination'}</Popup></Marker>)}
  </MapContainer>;
}
