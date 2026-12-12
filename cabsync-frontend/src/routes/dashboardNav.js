import { LayoutDashboard, MapPin, CarFront, CalendarDays, History, UserRound, Inbox, ToggleLeft } from 'lucide-react';
export const dashboardNav = role => role === 'DRIVER' ? [
 ['','Overview',LayoutDashboard],['requests','Incoming requests',Inbox],['active','Active ride',CarFront],['history','Ride history',History],['availability','Availability',ToggleLeft],['profile','Profile',UserRound]
] : [['','Overview',LayoutDashboard],['book','Book a ride',MapPin],['active','Active ride',CarFront],['bookings','My bookings',CalendarDays],['history','Ride history',History],['profile','Profile',UserRound]];
