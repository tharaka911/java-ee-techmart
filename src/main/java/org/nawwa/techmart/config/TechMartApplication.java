package org.nawwa.techmart.config;

import jakarta.annotation.sql.DataSourceDefinition;
import jakarta.jms.JMSDestinationDefinition;
import jakarta.ws.rs.ApplicationPath;
import jakarta.ws.rs.core.Application;

/**
 * Configures the REST API, PostgreSQL connection and JMS queue.
 *
 * These credentials are acceptable for this local assignment prototype.
 * A production system must load secrets from its deployment environment.
 */
@ApplicationPath("/api")
@DataSourceDefinition(
        name = "java:app/jdbc/TechMartDS",
        className = "org.postgresql.ds.PGSimpleDataSource",
        serverName = "localhost",
        portNumber = 5432,
        databaseName = "techmart",
        user = "postgres",
        password = "postgres"
)
@JMSDestinationDefinition(
        name = "java:global/jms/OrderQueue",
        interfaceName = "jakarta.jms.Queue",
        destinationName = "OrderQueue"
)
public class TechMartApplication extends Application {
}
