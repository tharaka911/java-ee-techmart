package org.nawwa.techmart.web;

import jakarta.ejb.EJB;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.CacheControl;
import jakarta.ws.rs.core.Response;
import org.nawwa.techmart.model.Product;
import org.nawwa.techmart.service.CatalogServiceLocal;

import java.math.BigDecimal;

@Path("/products")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ProductResource {
    @EJB
    private CatalogServiceLocal catalogService;

    @GET
    public Response list() {
        // The catalog is public, but inventory must not be cached by the browser.
        CacheControl cacheControl = new CacheControl();
        cacheControl.setNoCache(true);
        cacheControl.setNoStore(true);
        cacheControl.setMustRevalidate(true);
        return Response.ok(catalogService.findAll())
                .cacheControl(cacheControl)
                .build();
    }

    @POST
    public Response create(CreateProductRequest request) {
        Product product = catalogService.create(
                request.name, request.description, request.price, request.stockQuantity);
        return Response.status(Response.Status.CREATED).entity(product).build();
    }

    /** Simple JSON request object used by POST /products. */
    public static class CreateProductRequest {
        public String name;
        public String description;
        public BigDecimal price;
        public int stockQuantity;
    }
}
