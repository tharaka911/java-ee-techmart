package org.nawwa.techmart.web;

import jakarta.ejb.EJB;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.nawwa.techmart.service.SystemMetrics;

import java.util.Map;

@Path("/monitoring")
@Produces(MediaType.APPLICATION_JSON)
public class MonitoringResource {
    @EJB
    private SystemMetrics metrics;

    @GET
    public Map<String, Object> metrics() {
        return metrics.snapshot();
    }
}
