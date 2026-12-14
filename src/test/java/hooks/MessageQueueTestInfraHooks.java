package hooks;

import config.ConfigReader;
import exceptions.FrameworkException;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import org.apache.activemq.artemis.core.config.impl.ConfigurationImpl;
import org.apache.activemq.artemis.core.server.embedded.EmbeddedActiveMQ;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Self-contained message queue test infrastructure for {@code @mq} scenarios: starts an
 * in-process, pure-Java embedded Apache ActiveMQ Artemis broker — no native binary, no docker —
 * and points {@code mq.MessageQueueClient} at it via a system property, the same "zero setup on
 * dev" idea as {@code hooks.NoSqlTestInfraHooks}'/{@code hooks.EmailTestInfraHooks}' embedded
 * fakes. A real environment would point {@code mqUrl} at a real Kafka/RabbitMQ/MQ broker's JMS
 * endpoint via config instead — see CONTRIBUTING.md "Message queue testing (Kafka / RabbitMQ / MQ)".
 */
public class MessageQueueTestInfraHooks {

    private static final Logger logger = LogManager.getLogger(MessageQueueTestInfraHooks.class);

    private static volatile EmbeddedActiveMQ embeddedBroker;

    @Before("@mq")
    public synchronized void startEmbeddedBrokerIfNeeded() {
        if (embeddedBroker != null) {
            return;
        }
        try {
            int port = Integer.parseInt(ConfigReader.get("mqPort", "61616"));

            ConfigurationImpl configuration = new ConfigurationImpl();
            configuration.setPersistenceEnabled(false);
            configuration.setSecurityEnabled(false);
            configuration.setJMXManagementEnabled(false);
            configuration.addAcceptorConfiguration("tcp", "tcp://localhost:" + port);

            embeddedBroker = new EmbeddedActiveMQ();
            embeddedBroker.setConfiguration(configuration);
            embeddedBroker.start();

            System.setProperty("mqUrl", "tcp://localhost:" + port);
            logger.info("📬 Embedded fake message broker (Artemis) started [tcp://localhost:{}].", port);
        } catch (Exception e) {
            throw new FrameworkException("❌ Could not start the embedded message broker", e);
        }
    }

    @AfterAll
    public static void stopEmbeddedBroker() {
        if (embeddedBroker == null) {
            return;
        }
        try {
            embeddedBroker.stop();
            logger.info("🔌 Embedded fake message broker (Artemis) stopped.");
        } catch (Exception e) {
            logger.warn("⚠️ Failed to stop the embedded message broker: {}", e.getMessage());
        } finally {
            embeddedBroker = null;
        }
    }
}
