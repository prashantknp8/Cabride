package com.cabride.ride_service.Pricing;
import com.cabride.ride_service.Client.*;
import com.cabride.ride_service.Entity.RideStop;
import com.cabride.ride_service.Enums.*;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
class OngoingPricingTest {
    @Test void remainingRouteSharesOnlyFutureLegs() {
        UUID a=UUID.randomUUID(), b=UUID.randomUUID();
        var routing=mock(RoutingProvider.class);
        when(routing.calculateRoute(anyList())).thenReturn(new RouteResult(3000,300,"",List.of(new RouteLegResult(1000,100),new RouteLegResult(1000,100),new RouteLegResult(1000,100))));
        var plan=new RidePricingService().remaining(List.of(stop(a,1,StopType.PICKUP,StopStatus.COMPLETED),stop(b,2,StopType.PICKUP,StopStatus.PENDING),stop(a,3,StopType.DROP,StopStatus.PENDING),stop(b,4,StopType.DROP,StopStatus.PENDING)),routing,new BigDecimal("15"));
        assertEquals(new BigDecimal("22.50"),plan.quote().bookingFares().get(a));
        assertEquals(new BigDecimal("22.50"),plan.quote().bookingFares().get(b));
    }
    private RideStop stop(UUID id,int seq,StopType type,StopStatus status) {
        return RideStop.builder().bookingId(id).sequence(seq).stopType(type).status(status).latitude(26.0).longitude(80.0).build();
    }
}
