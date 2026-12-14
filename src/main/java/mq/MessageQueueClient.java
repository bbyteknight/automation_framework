package mq;

import config.ConfigReader;
import exceptions.FrameworkException;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.MessageProducer;
import jakarta.jms.Queue;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import org.apache.activemq.artemis.jms.client.ActiveMQConnectionFactory;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Real JMS producer/consumer (Jakarta Messaging + Artemis' own client — the actual protocol
 * implementation, the same library a production app would use) against whatever {@code mqUrl}
 * config points at — an in-process embedded Apache ActiveMQ Artemis broker, started for
 * {@code @mq} scenarios by {@code hooks.MessageQueueTestInfraHooks}, by default, or a real
 * broker if pointed at one instead — the same "real client against a fake-or-real server" shape
 * as {@code db.MongoClientWrapper}/{@code email.EmailReader}. See CONTRIBUTING.md "Message queue
 * testing (Kafka / RabbitMQ / MQ)".
 */
public final class MessageQueueClient {

    /** ScenarioContext key steps.MessageQueueSteps stashes its open {@link Listener}s under
     * (by queue name), for hooks.Hooks to close them all after the scenario. */
    public static final String CONTEXT_KEY = "mqListeners";

    private MessageQueueClient() {
    }

    /** Publishes a text message to the given queue, with the given message properties (used for
     * field-based assertions — see steps.MessageQueueSteps). */
    public static void publish(String queueName, String body, Map<String, String> properties) {
        try (Connection connection = connectionFactory().createConnection()) {
            connection.start();
            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            Queue queue = session.createQueue(queueName);
            MessageProducer producer = session.createProducer(queue);

            TextMessage message = session.createTextMessage(body);
            for (Map.Entry<String, String> property : properties.entrySet()) {
                message.setStringProperty(property.getKey(), property.getValue());
            }
            producer.send(message);
        } catch (JMSException e) {
            throw new FrameworkException("❌ Could not publish to queue \"" + queueName + "\"", e);
        }
    }

    /** Starts listening on the given queue, collecting every message it receives from this
     * point on — for an Awaitility poll to search through (see steps.MessageQueueSteps). Must
     * be {@link #close()}d when done with it. */
    public static Listener listen(String queueName) {
        return new Listener(queueName);
    }

    private static ConnectionFactory connectionFactory() {
        return new ActiveMQConnectionFactory(ConfigReader.get("mqUrl", "tcp://localhost:61616"));
    }

    public static final class Listener implements AutoCloseable {

        private final Connection connection;
        private final Session session;
        private final MessageConsumer consumer;
        private final List<Message> received = new CopyOnWriteArrayList<>();

        private Listener(String queueName) {
            try {
                connection = connectionFactory().createConnection();
                connection.start();
                session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
                Queue queue = session.createQueue(queueName);
                consumer = session.createConsumer(queue);
                consumer.setMessageListener(received::add);
            } catch (JMSException e) {
                throw new FrameworkException("❌ Could not subscribe to queue \"" + queueName + "\"", e);
            }
        }

        /** Every message received on this queue so far, in arrival order. */
        public List<Message> received() {
            return received;
        }

        @Override
        public void close() {
            try {
                consumer.close();
                session.close();
                connection.close();
            } catch (JMSException e) {
                throw new FrameworkException("❌ Could not close a queue listener", e);
            }
        }
    }
}
