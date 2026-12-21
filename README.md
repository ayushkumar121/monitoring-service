# monitoring-service

A New Relic style monitoring service for Spring applications. Run one server, and add a Java agent to each service you
want to monitor.

- **APIs:** throughput, response times and errors
- **Traffic:** IP addresses and countries
- **Database:** MySQL queries
- **Logs:** Logback and Log4j 2, at the level you choose for each service
- **External:** External API calls 

## Setup

You need Java 21+ and MySQL 8.0.19+. Monitored services need Java 21+ and Spring Boot 3+ (Spring MVC).

### 1. Get the jars

Download `monitoring-server-<version>.jar` and `monitoring-agent-<version>.jar` from the
[latest release](https://github.com/ayushkumar121/monitoring-service/releases/latest), or
[build them yourself](#building-from-source). Replace `<version>` in the commands below with the version you have.

### 2. Create the database

```sql
CREATE DATABASE monitoring;
CREATE USER 'monitoring'@'localhost' IDENTIFIED BY 'choose-a-password';
GRANT ALL PRIVILEGES ON monitoring.* TO 'monitoring'@'localhost';
```

If MySQL runs on another machine, use `'%'` instead of `'localhost'`.

### 3. Start the server

```bash
export MONITORING_DB_URL=jdbc:mysql://localhost:3306/monitoring
export MONITORING_DB_USER=monitoring
export MONITORING_DB_PASSWORD='choose-a-password'
export MONITORING_SERVICE_ACCOUNT_EMAIL=service@example.com
export MONITORING_SERVICE_ACCOUNT_PASSWORD='8-to-72-characters'

java -jar monitoring-server-<version>.jar
```

Optional: `SERVER_PORT` (default 8080), and `MONITORING_COUNTRY_DB`, the path of a country database to use instead of
the one in the jar.

### 4. Get an API key

1. Open <http://localhost:8080> and log in with the service account.
2. Create a namespace and a user, then add the user to the namespace as `ADMIN`.
3. Log in as that user and create a key under **KEYS**.

Copy the user's password and the key when you create them. Each is shown only once.

### 5. Add the agent to a service

```bash
export MONITORING_API_KEY='mon_...'

java -javaagent:monitoring-agent-<version>.jar=server=http://localhost:8080,app=my-service \
     -jar my-service.jar
```

The service appears on the dashboard within a few seconds. If the server is down, the service keeps working as normal.

Optional agent settings, added after a comma:

- `ip-addresses=shortened` stores `203.0.113.0` instead of the full IP address.
- `trusted-proxies=203.0.113.7;198.51.100.0/24` trusts `X-Forwarded-For` from these public proxies. Quote the whole
  `-javaagent` option, because of the `;`.
- `instance-name=orders-1` names this copy of the service on the Instances tab, instead of its hostname. Can also be
  set with `MONITORING_INSTANCE_NAME`, which is handy in containers, where the hostname is a random ID.

## HTTPS

Use a reverse proxy that sends `X-Forwarded-Proto`, `X-Forwarded-Host` and `X-Forwarded-Port`, and start the server with
`SERVER_FORWARD_HEADERS_STRATEGY=framework`.

## Updating

Back up the database, then replace the server jar and restart. Database changes apply on startup. For an agent, replace
its jar and restart the service.

## Building from source

You also need Maven. To see countries in traffic, first put
[GeoLite2-Country.mmdb](https://dev.maxmind.com/geoip/geolite2-free-geolocation-data) in
`monitoring-server/src/main/resources/geo/`. It's packed into the server jar, so check MaxMind's licence before sharing
the jar.

```bash
mvn clean package
```

The jars are `monitoring-server/target/monitoring-server-1.0-SNAPSHOT.jar` and
`monitoring-agent/target/monitoring-agent-1.0-SNAPSHOT.jar`.