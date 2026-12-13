# CabSync frontend — F1

Node.js 22 recommended. Run `npm install`, copy `.env.example` to `.env`, then `npm run dev`. Open the URL printed by Vite. Run `npm run build` to verify the production bundle.

F1 contains the design tokens, responsive shell, starter home page, reusable components, router and Axios client. Login and registration are placeholders; no authentication or ride requests are sent yet. Inter is a preferred font with system fallback (no external font dependency).

The API Gateway configuration in the supplied backend uses port 8080 and explicitly routes `/api/auth/**`. Verify CORS and ride-service routing before integrating actual requests. No JWT storage or interceptors are implemented yet.

## F2
Responsive landing page. Route artwork is illustrative; booking and authentication are not connected yet.

## F3 authentication
Start Eureka, auth-service, API gateway and required databases/services. Use localhost:5173 and VITE_API_BASE_URL=http://localhost:8080. Register then log in as Passenger (CUSTOMER) or Driver. Dashboard routes are placeholders. Tokens use sessionStorage (refresh survives in same tab, not browser restart); backend remains responsible for JWT verification and authorization. Test invalid login, duplicate registration, refresh, logout and wrong-role routes. No refresh-token endpoint is implemented.

## F4.1 dashboard foundation
Role-protected nested dashboard routes, responsive navigation, account header and reusable cards. All ride statistics and feature pages are placeholders until API integration.

## F4.2
Passenger overview reads requests, active rides and pending proposals via the gateway. Booking and consent actions are deferred.

### F4.3 Driver dashboard
Read-only overview uses GET /api/drivers/me, /api/ride-requests/incoming and /api/rides/active through the gateway. A driver-service profile is required before fetching rides or requests. A missing profile (or incorrect gateway path) can return 404. Profile creation and availability changes are deferred to F4.4/F4.5; request acceptance is deferred to F4.6. Incoming requests are open requests capped at 100 by the backend, not personalized matches. Coordinates are shown until mapping is implemented. Refresh manually to reload. No new dependencies.

## F4.4
Passenger and driver profile pages use GET/PUT /api/users/me. Driver onboarding uses GET /api/drivers/me and POST /api/drivers. Existing driver details are read-only; no update endpoint exists. A missing driver profile is identified by the backend 404 message.

## F4.5
Driver availability on dashboard and /driver/availability uses PATCH /api/drivers/me/status. Only AVAILABLE/OFFLINE are selectable; refresh after uncertain failures.

## F4.6
Dedicated active ride, incoming request and passenger booking/request pages. Accept, confirm, start, ordered stop progression and completion use existing APIs. Refresh after mutations; no automatic retries. Passenger bookings page displays request records, not booking entities.

## F4.7 history
Requires the matching ride-service controller update (GET /api/rides/history). Passenger history is booking-scoped; driver history is ride-scoped. Dates are server-local timestamps. No driver earnings are inferred.

## F5.1 — Interactive map
Run `npm install` before `npm run dev` or `npm run build` (new Leaflet and React Leaflet dependencies). Open `/passenger/book`. The map defaults to Kanpur; location is requested only after clicking the location button. Geolocation requires localhost or HTTPS and permission. Tiles require internet access and are subject to OpenStreetMap tile usage policy. No booking, geocoding or route calculation is performed in this batch.

### F5.2
Select pickup and destination on the map, drag markers, use GPS as pickup, swap or clear points. Coordinates are validated locally; no booking is submitted.

## Day 3 combined F5.3–F5.9
Uses F4.7 ride-service backend. Create request, search/join existing shared rides, review route/fare previews, consent, and retrieve booking fare ledger. New requests are normal open requests; backend creates SOLO rides and does not accept a ride preference. The indicative fare uses straight-line distance and ₹15/km, not a road quote. Existing shared rides must be available in backend data. Proposal IDs are stored per request in sessionStorage for recovery within the tab. Active ride stop booking IDs are not ownership-filtered; fare endpoint enforces ownership. History fare uses actual booking ID. No new dependencies beyond F5.1. Run npm install, npm run build, npm run dev; verify two-role lifecycle, shared matching, consent, fare ownership and responsive rendering locally. Static syntax/import checks only; production build unavailable here (Vite missing).
