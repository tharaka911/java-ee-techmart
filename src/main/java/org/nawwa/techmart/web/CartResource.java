package org.nawwa.techmart.web;

import jakarta.ejb.EJB;
import jakarta.enterprise.context.SessionScoped;
import jakarta.ws.rs.DELETE;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.QueryParam;
import jakarta.ws.rs.core.MediaType;
import org.nawwa.techmart.model.Product;
import org.nawwa.techmart.model.PurchaseOrder;
import org.nawwa.techmart.service.CatalogServiceLocal;
import org.nawwa.techmart.service.OrderServiceLocal;
import org.nawwa.techmart.service.ShoppingCartBean;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Path("/cart")
@Produces(MediaType.APPLICATION_JSON)
@SessionScoped
public class CartResource implements Serializable {
    private static final long serialVersionUID = 1L;

    // This stateful EJB belongs to the current browser session.
    @EJB
    private ShoppingCartBean cart;

    @EJB
    private CatalogServiceLocal catalogService;

    @EJB
    private OrderServiceLocal orderService;

    @GET
    public Map<String, Object> view() {
        List<Map<String, Object>> items = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;

        for (Map.Entry<Long, Integer> entry : cart.snapshot().entrySet()) {
            Product product = catalogService.find(entry.getKey());
            BigDecimal subtotal = product.getPrice().multiply(BigDecimal.valueOf(entry.getValue()));

            Map<String, Object> item = new LinkedHashMap<>();
            item.put("productId", product.getId());
            item.put("name", product.getName());
            item.put("quantity", entry.getValue());
            item.put("unitPrice", product.getPrice());
            item.put("subtotal", subtotal);
            items.add(item);
            total = total.add(subtotal);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("items", items);
        result.put("total", total);
        return result;
    }

    @POST
    @Path("/items/{productId}")
    public Map<String, Object> add(
            @PathParam("productId") long productId,
            @QueryParam("quantity") Integer quantity) {
        catalogService.find(productId); // Validate before changing the cart.
        cart.add(productId, quantity == null ? 1 : quantity);
        return view();
    }

    @DELETE
    @Path("/items/{productId}")
    public Map<String, Object> remove(@PathParam("productId") long productId) {
        cart.remove(productId);
        return view();
    }

    @DELETE
    public Map<String, Object> clear() {
        cart.clear();
        return view();
    }

    @POST
    @Path("/checkout")
    public PurchaseOrder checkout() {
        PurchaseOrder order = orderService.placeOrder(cart.snapshot());
        cart.clear();
        return order;
    }
}
