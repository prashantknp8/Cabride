import { Link } from 'react-router-dom';
import Card from '../components/Card.jsx';
export default function Placeholder({ title, description }) { return <Card><h1 className="text-2xl font-bold">{title}</h1><p className="my-4 text-slate-600">{description}</p><Link className="font-semibold text-brand-dark underline" to="/">Back to home</Link></Card>; }
