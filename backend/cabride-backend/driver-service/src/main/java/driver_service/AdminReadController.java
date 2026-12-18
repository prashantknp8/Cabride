package driver_service;
import driver_service.repository.*;
import driver_service.entity.*;
import driver_service.enums.*;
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
 private final DriverRepository drivers;
 public AdminReadController(DriverRepository drivers){this.drivers=drivers;}
 @GetMapping("/drivers")
 public Map<String,Object> drivers(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size, @RequestParam(required=false) DriverStatus status) {
  if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
  var pageable=PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.asc("id")));
  var probe=new Driver(); probe.setStatus(status);
  var result=status==null ? drivers.findAll(pageable) : drivers.findAll(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("rating","totalRides","vehicleCapacity")),pageable);
  var rows=result.map(e->{ Map<String,Object> row=new LinkedHashMap<>(); row.put("id",e.getId()); row.put("userId",e.getUserId()); row.put("status",e.getStatus()); row.put("vehicleCapacity",e.getVehicleCapacity()); row.put("rating",e.getRating()); row.put("totalRides",e.getTotalRides()); row.put("createdAt",e.getCreatedAt()); return row; }).getContent();
  return Map.of("content",rows,"page",page,"size",size,"totalElements",result.getTotalElements(),"totalPages",result.getTotalPages());
 }
 @GetMapping("/summary") public Map<String,Object> summary(){ Map<String,Object> result=new LinkedHashMap<>();
 result.put("driversTotal",drivers.count());
 Map<String,Long> driversCounts=new LinkedHashMap<>(); for(var status:DriverStatus.values()){var probe=new Driver(); probe.setStatus(status); driversCounts.put(status.name(),drivers.count(Example.of(probe,ExampleMatcher.matching().withIgnorePaths("rating","totalRides","vehicleCapacity"))));} result.put("driversByStatus",driversCounts);
 return result; }
}
