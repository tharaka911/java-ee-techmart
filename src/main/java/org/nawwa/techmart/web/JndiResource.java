package org.nawwa.techmart.web;

import jakarta.ejb.EJB;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import org.nawwa.techmart.service.CatalogServiceLocal;

import javax.naming.InitialContext;
import javax.naming.NamingException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Demonstrates dependency injection and the equivalent manual JNDI lookup. */
@Path("/jndi")
@Produces(MediaType.APPLICATION_JSON)
public class JndiResource {
    @EJB
    private CatalogServiceLocal injectedCatalog;

    @GET
    public Map<String, Object> demonstrate() throws NamingException {
        String jndiName = "java:module/CatalogService!org.nawwa.techmart.service.CatalogServiceLocal";
        CatalogServiceLocal lookedUpCatalog =
                (CatalogServiceLocal) new InitialContext().lookup(jndiName);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("recommendedApproach", "@EJB dependency injection");
        result.put("manualJndiName", jndiName);
        result.put("injectedProductCount", injectedCatalog.count());
        result.put("lookedUpProductCount", lookedUpCatalog.count());
        return result;
    }
}
