package com.cabride.ride_service;
import com.cabride.ride_service.Repository.*;
import com.cabride.ride_service.Entity.*;
import com.cabride.ride_service.Enums.*;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
@RestController
@RequestMapping("/internal/admin")
@PreAuthorize("hasRole('ADMIN')")
@Transactional(readOnly=true)
public class AdminReadController {
 private final RideRepository rides;
 private final RideBookingRepository bookings;
 private final RouteChangeProposalRepository proposals;
 public AdminReadController(RideRepository rides, RideBookingRepository bookings, RouteChangeProposalRepository proposals){this.rides=rides;this.bookings=bookings;this.proposals=proposals;}
 @GetMapping("/rides")
 public Map<String,Object> rides(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size, @RequestParam(required=false) RideStatus status) {
  if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
  var pageable=PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.asc("id")));
  var probe=new Ride(); probe.setStatus(status);
  var result=status==null ? rides.findAll(pageable) : rides.findAll(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("routeVersion")),pageable);
  var rows=result.map(e->{ Map<String,Object> row=new LinkedHashMap<>(); row.put("id",e.getId()); row.put("driverId",e.getDriverId()); row.put("rideType",e.getRideType()); row.put("status",e.getStatus()); row.put("availableSeats",e.getAvailableSeats()); row.put("routeVersion",e.getRouteVersion()); row.put("createdAt",e.getCreatedAt()); return row; }).getContent();
  return Map.of("content",rows,"page",page,"size",size,"totalElements",result.getTotalElements(),"totalPages",result.getTotalPages());
 }
 @GetMapping("/bookings")
 public Map<String,Object> bookings(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size, @RequestParam(required=false) BookingStatus status) {
  if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
  var pageable=PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.asc("id")));
  var probe=new RideBooking(); probe.setStatus(status);
  var result=status==null ? bookings.findAll(pageable) : bookings.findAll(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("id")),pageable);
  var rows=result.map(e->{ Map<String,Object> row=new LinkedHashMap<>(); row.put("id",e.getId()); row.put("rideId",e.getRideId()); row.put("passengerId",e.getPassengerId()); row.put("status",e.getStatus()); row.put("fare",e.getFare()); row.put("createdAt",e.getCreatedAt()); return row; }).getContent();
  return Map.of("content",rows,"page",page,"size",size,"totalElements",result.getTotalElements(),"totalPages",result.getTotalPages());
 }
 @GetMapping("/proposals")
 public Map<String,Object> proposals(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size, @RequestParam(required=false) RouteChangeProposalStatus status) {
  if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
  var pageable=PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.asc("id")));
  var probe=new RouteChangeProposal(); probe.setStatus(status);
  var result=status==null ? proposals.findAll(pageable) : proposals.findAll(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("id")),pageable);
  var rows=result.map(e->{ Map<String,Object> row=new LinkedHashMap<>(); row.put("id",e.getId()); row.put("rideId",e.getRideId()); row.put("requestingBookingId",e.getRequestingBookingId()); row.put("status",e.getStatus()); row.put("baseRouteVersion",e.getBaseRouteVersion()); row.put("proposedRouteVersion",e.getProposedRouteVersion()); row.put("createdAt",e.getCreatedAt()); row.put("expiresAt",e.getExpiresAt()); return row; }).getContent();
  return Map.of("content",rows,"page",page,"size",size,"totalElements",result.getTotalElements(),"totalPages",result.getTotalPages());
 }
 @GetMapping("/summary") public Map<String,Object> summary(){ Map<String,Object> result=new LinkedHashMap<>();
 result.put("ridesTotal",rides.count());
 Map<String,Long> ridesCounts=new LinkedHashMap<>(); for(var status:RideStatus.values()){var probe=new Ride(); probe.setStatus(status); ridesCounts.put(status.name(),rides.count(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("routeVersion"))));} result.put("ridesByStatus",ridesCounts);
 result.put("bookingsTotal",bookings.count());
 Map<String,Long> bookingsCounts=new LinkedHashMap<>(); for(var status:BookingStatus.values()){var probe=new RideBooking(); probe.setStatus(status); bookingsCounts.put(status.name(),bookings.count(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("id"))));} result.put("bookingsByStatus",bookingsCounts);
 result.put("proposalsTotal",proposals.count());
 Map<String,Long> proposalsCounts=new LinkedHashMap<>(); for(var status:RouteChangeProposalStatus.values()){var probe=new RouteChangeProposal(); probe.setStatus(status); proposalsCounts.put(status.name(),proposals.count(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("id"))));} result.put("proposalsByStatus",proposalsCounts);
 Map<String,Long> types=new LinkedHashMap<>(); for(var type:RideType.values()){var probe=new Ride(); probe.setRideType(type); types.put(type.name(),rides.count(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("routeVersion"))));} result.put("ridesByType",types);
 return result; }
}
