import {LiveProvider} from './context/LiveContext';
import { Routes, Route } from 'react-router-dom';
import AppLayout from './layouts/AppLayout.jsx';
import DashboardLayout from './layouts/DashboardLayout.jsx';
import Home from './pages/Home.jsx';
import Placeholder from './pages/Placeholder.jsx';
import AuthPage from './pages/auth/AuthPage.jsx';
import ProtectedRoute from './routes/ProtectedRoute.jsx';
import { AuthProvider } from './context/AuthContext.jsx';
import PassengerDashboard from './pages/passenger/PassengerDashboard.jsx';
import DriverDashboard from './pages/driver/DriverDashboard.jsx';
import DashboardSection from './pages/DashboardSection.jsx';
import AvailabilityPage from './pages/driver/AvailabilityPage.jsx';
import RideWorkspace from './pages/RideWorkspace.jsx';
import HistoryPage from './pages/HistoryPage.jsx';
import BookingPage from './pages/passenger/BookingPage.jsx';
import ProfilePage from './pages/ProfilePage.jsx';
import { dashboardNav } from './routes/dashboardNav.js';
export default function App(){return <AuthProvider><LiveProvider><Routes><Route element={<AppLayout/>}><Route index element={<Home/>}/><Route path="login" element={<AuthPage key="login" mode="login"/>}/><Route path="register" element={<AuthPage key="register" mode="register"/>}/><Route path="*" element={<Placeholder title="Page not found" description="This page does not exist."/>}/></Route>{[['CUSTOMER','passenger',PassengerDashboard],['DRIVER','driver',DriverDashboard]].map(([role,path,Overview])=><Route key={role} element={<ProtectedRoute role={role}/>}><Route path={path} element={<DashboardLayout/>}><Route index element={<Overview/>}/>{dashboardNav(role).filter(([slug])=>slug).map(([slug,title])=><Route key={slug} path={slug} element={slug==='book'&&role==='CUSTOMER'?<BookingPage/>:slug==='history'?<HistoryPage key={role} role={role}/>:slug==='profile'?<ProfilePage/>:slug==='availability'&&role==='DRIVER'?<AvailabilityPage/>:['active','requests','bookings'].includes(slug)?<RideWorkspace key={role+slug} role={role} mode={slug}/>:<DashboardSection title={title}/>}/>)}</Route></Route>)}</Routes></LiveProvider></AuthProvider>}
