# F6.8 gateway routing
Native STOMP endpoint: ws://localhost:8080/ws. The gateway forwards the upgrade to ride-service using Eureka and preserves the path. JWT authentication remains in STOMP CONNECT at ride-service. Existing REST routes and origin restrictions are unchanged.

Run from the parent backend: `mvn -pl api-gateway -am clean test`. Start Eureka, ride-service and gateway. Temporarily set frontend VITE_WS_URL=ws://localhost:8080/ws and restart Vite. Check browser Network > WS for HTTP 101 and STOMP CONNECTED. Verify invalid JWT is rejected and authorized GPS and lifecycle events arrive. Restore the direct endpoint if troubleshooting. Single ride-service instance assumed for the in-memory STOMP broker.
