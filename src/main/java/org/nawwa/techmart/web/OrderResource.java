package org.nawwa.techmart.web;

import jakarta.ejb.EJB;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.nawwa.techmart.model.PurchaseOrder;
import org.nawwa.techmart.service.OrderServiceLocal;

import java.util.List;

@Path("/orders")
@Produces(MediaType.APPLICATION_JSON)
public class OrderResource {
    @EJB
    private OrderServiceLocal orderService;

    @GET
    public List<PurchaseOrder> list() {
        return orderService.findAll();
    }
}
