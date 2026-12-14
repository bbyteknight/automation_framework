@api @mq @smoke
Feature: Message queue testing (Kafka / RabbitMQ / MQ)

  Validates against an in-process, embedded Apache ActiveMQ Artemis broker
  (hooks.MessageQueueTestInfraHooks, started for any @mq scenario) via real JMS
  (mq.MessageQueueClient), with Awaitility polling for the async assertion — zero external
  setup. Point mqUrl at a real broker's JMS endpoint via config to run this against it instead;
  see CONTRIBUTING.md "Message queue testing (Kafka / RabbitMQ / MQ)".

  Scenario: A user registration action publishes a RegistrationCompleted event
    Given the "user-events" queue is being observed
    When the user completes registration with email "new.user@example.test", publishing to "user-events"
    Then an event "RegistrationCompleted" should be published to "user-events" with field "email" equal to "new.user@example.test"
