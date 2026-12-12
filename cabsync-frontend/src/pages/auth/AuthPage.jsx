import { useState } from 'react';
import { Link, Navigate, useNavigate, useLocation } from 'react-router-dom';
import { CarFront, Users, ShieldCheck } from 'lucide-react';
import { useAuth } from '../../context/AuthContext';
import { register } from '../../api/authApi';
import { dashboardPath } from '../../utils/session';
import Button from '../../components/Button';
export default function AuthPage({mode}) {
  const signup = mode === 'register';
  const {user, signIn} = useAuth();
  const navigate = useNavigate(); const location = useLocation();
  const [role,setRole] = useState('CUSTOMER');
  const [busy,setBusy] = useState(false); const [error,setError] = useState('');
  if (user) return <Navigate to={dashboardPath(user.role)} replace/>;
  async function submit(e) {
    e.preventDefault(); setError('');
    const body = Object.fromEntries(new FormData(e.currentTarget));
    body.email = body.email.trim();
    if (signup) {
      if (body.password !== body.confirmPassword) { setError('Passwords do not match.'); return; }
      delete body.confirmPassword; body.role = role;
      body.firstName = body.firstName.trim(); body.lastName = body.lastName.trim();
      if (!body.firstName || !body.lastName) { setError('Enter both names.'); return; }
    }
    setBusy(true);
    try {
      if (signup) { await register(body); navigate('/login',{replace:true,state:{registered:true}}); }
      else { const session = await signIn(body); navigate(dashboardPath(session.role),{replace:true}); }
    } catch (err) { const msg = err.response?.data?.message; setError(typeof msg === 'string' ? msg : err.response ? 'Request failed. Please check your details.' : err.code === 'ERR_NETWORK' ? 'Cannot reach CabSync. Check the API gateway.' : err.message || 'Please try again.'); }
    finally { setBusy(false); }
  }
  const field = (label,name,type='text',props={}) => <label className="block text-sm font-semibold text-slate-700">{label}<input name={name} type={type} required className="mt-1.5 w-full rounded-xl border border-slate-300 bg-white px-4 py-3 font-normal" {...props}/></label>;
  return <section className="mx-auto grid max-w-5xl overflow-hidden rounded-3xl border border-slate-200 bg-white shadow-sm md:grid-cols-2">
    <aside className="flex flex-col justify-center bg-brand-deep p-10 text-white"><CarFront size={44}/><p className="mt-8 text-sm font-semibold text-emerald-300">YOUR JOURNEY, IN SYNC</p><h1 className="mt-3 text-4xl font-bold leading-tight">Share your ride. Travel smarter.</h1><p className="mt-5 text-emerald-100">Connect with riders, share routes and split fares fairly.</p><div className="mt-10 flex items-center gap-3 text-sm"><ShieldCheck/> Consent-based shared rides</div></aside>
    <div className="p-6 sm:p-10"><h2 className="text-3xl font-bold">{signup?'Create your account':'Welcome back'}</h2><p className="mt-2 text-sm text-slate-500">{signup?'Start your journey with CabSync.':'Sign in to continue to CabSync.'}</p>
    {location.state?.registered && !signup && <p role="status" className="mt-4 rounded-xl bg-emerald-50 p-3 text-emerald-800">Account created. Please sign in.</p>}
    <form onSubmit={submit} className="mt-6 space-y-4">
    {signup && <><fieldset><legend className="mb-2 text-sm font-semibold">Join as</legend><div className="grid grid-cols-2 gap-3">{[['CUSTOMER','Passenger',Users],['DRIVER','Driver',CarFront]].map(([value,label,Icon])=><button key={value} type="button" aria-pressed={role===value} onClick={()=>setRole(value)} className={`flex items-center justify-center gap-2 rounded-xl border p-3 text-sm font-semibold ${role===value?'border-brand-dark bg-emerald-50 text-brand-deep':'border-slate-200'}`}><Icon size={18}/>{label}</button>)}</div></fieldset><div className="grid grid-cols-2 gap-3">{field('First name','firstName','text',{autoComplete:'given-name'})}{field('Last name','lastName','text',{autoComplete:'family-name'})}</div></>}
    {field('Email','email','email',{autoComplete:'email'})}{signup&&field('Phone number','phoneNumber','tel',{pattern:'[6-9][0-9]{9}',title:'10 digits starting with 6–9',autoComplete:'tel-national'})}{field('Password','password','password',{minLength:signup?8:undefined,autoComplete:signup?'new-password':'current-password'})}{signup&&field('Confirm password','confirmPassword','password',{minLength:8,autoComplete:'new-password'})}
    {error&&<p role="alert" className="rounded-xl bg-red-50 p-3 text-sm text-red-800">{error}</p>}<Button type="submit" disabled={busy} className="w-full">{busy?'Please wait…':signup?'Create account':'Sign in'}</Button></form><p className="mt-5 text-center text-sm text-slate-600">{signup?'Already registered?':'New to CabSync?'} <Link className="font-semibold text-brand-dark" to={signup?'/login':'/register'}>{signup?'Sign in':'Create account'}</Link></p></div></section>;
}
