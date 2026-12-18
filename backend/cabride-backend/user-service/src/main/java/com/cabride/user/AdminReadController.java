package com.cabride.user;
import com.cabride.user.repository.*;
import com.cabride.user.entity.*;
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
 private final UserProfileRepository passengers;
 public AdminReadController(UserProfileRepository passengers){this.passengers=passengers;}
 @GetMapping("/passengers")
 public Map<String,Object> passengers(@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size) {
  if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
  var pageable=PageRequest.of(page,size,Sort.by(Sort.Order.desc("createdAt"),Sort.Order.asc("id")));
  var result=passengers.findAll(pageable);
  var rows=result.map(e->{ Map<String,Object> row=new LinkedHashMap<>(); row.put("id",e.getId()); row.put("userId",e.getUserId()); row.put("firstName",e.getFirstName()); row.put("lastName",e.getLastName()); row.put("createdAt",e.getCreatedAt()); return row; }).getContent();
  return Map.of("content",rows,"page",page,"size",size,"totalElements",result.getTotalElements(),"totalPages",result.getTotalPages());
 }
 @GetMapping("/summary") public Map<String,Object> summary(){ Map<String,Object> result=new LinkedHashMap<>();
 result.put("passengersTotal",passengers.count());
 return result; }
}
