package com.cabride.admin;
import java.util.*;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.*;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;
@RestController
@RequestMapping("/api/admin")
public class AdminDataController {
 private final DiscoveryClient discovery;
 private final RestClient client;
 public AdminDataController(DiscoveryClient discovery){this.discovery=discovery; var factory=new SimpleClientHttpRequestFactory(); factory.setConnectTimeout(3000); factory.setReadTimeout(5000); client=RestClient.builder().requestFactory(factory).build();}
 private Map<?,?> fetch(String service,String path,String token,Integer page,Integer size,String status){
  var instances=discovery.getInstances(service); if(instances.isEmpty()) throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Service unavailable: "+service);
  var uri=UriComponentsBuilder.fromUri(instances.get(0).getUri()).path("/internal/admin/"+path);
  if(page!=null){uri.queryParam("page",page).queryParam("size",size); if(status!=null) uri.queryParam("status",status);}
  try {return client.get().uri(uri.build().encode().toUri()).header(HttpHeaders.AUTHORIZATION,token).retrieve().body(Map.class);}
  catch(HttpClientErrorException ex){if(ex.getStatusCode().value()==400) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid filter or pagination"); throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,"Upstream request rejected");}
  catch(RestClientException ex){throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,"Service unavailable: "+service);}
 }
 @GetMapping("/dashboard") public Map<String,Object> dashboard(@RequestHeader(HttpHeaders.AUTHORIZATION) String token){Map<String,Object> result=new LinkedHashMap<>(); for(String service:List.of("user-service","driver-service","ride-service")) result.put(service,fetch(service,"summary",token,null,null,null)); return result;}
 @GetMapping("/{resource:passengers|drivers|rides|bookings|proposals}") public Map<?,?> list(@PathVariable String resource,@RequestHeader(HttpHeaders.AUTHORIZATION) String token,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="20") int size,@RequestParam(required=false) String status){
  if(page<0 || size<1 || size>100) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Invalid pagination");
  String service=switch(resource){case "passengers" -> "user-service"; case "drivers" -> "driver-service"; default -> "ride-service";};
  return fetch(service,resource,token,page,size,status);
 }
}
