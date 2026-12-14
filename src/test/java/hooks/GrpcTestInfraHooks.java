package hooks;

import config.ConfigReader;
import exceptions.FrameworkException;
import grpc.greeter.GreeterGrpc;
import grpc.greeter.HelloReply;
import grpc.greeter.HelloRequest;
import io.cucumber.java.AfterAll;
import io.cucumber.java.Before;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.stub.StreamObserver;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;

/**
 * Self-contained gRPC test infrastructure for {@code @grpc} scenarios: starts an in-process
 * embedded gRPC server implementing the {@code Greeter} service (from
 * src/main/proto/greeter.proto) and points {@code grpc.GrpcClient} at it via system properties
 * — no external process, same "zero setup on dev" idea as this layer's other embedded fakes
 * (GreenMail/Artemis/WireMock). See CONTRIBUTING.md "GraphQL and gRPC support".
 */
public class GrpcTestInfraHooks {

    private static final Logger logger = LogManager.getLogger(GrpcTestInfraHooks.class);
    private static volatile Server grpcServer;

    @Before("@grpc")
    public synchronized void startEmbeddedServerIfNeeded() {
        if (grpcServer != null) {
            return;
        }
        try {
            int port = Integer.parseInt(ConfigReader.get("grpcPort", "6565"));
            grpcServer = ServerBuilder.forPort(port)
                    .addService(new GreeterServiceImpl())
                    .build()
                    .start();

            System.setProperty("grpcHost", "localhost");
            System.setProperty("grpcPort", String.valueOf(port));
            logger.info("📡 Embedded gRPC server (Greeter) started [localhost:{}].", port);
        } catch (IOException e) {
            throw new FrameworkException("❌ Could not start the embedded gRPC server", e);
        }
    }

    @AfterAll
    public static void stopEmbeddedServer() {
        if (grpcServer != null) {
            grpcServer.shutdownNow();
            grpcServer = null;
            logger.info("🔌 Embedded gRPC server stopped.");
        }
    }

    // Stands in for a real application's gRPC server — this framework has no application of
    // its own to drive, the same reasoning as hooks.EmailTestInfraHooks'/
    // hooks.MessageQueueTestInfraHooks' embedded fakes.
    private static final class GreeterServiceImpl extends GreeterGrpc.GreeterImplBase {
        @Override
        public void sayHello(HelloRequest request, StreamObserver<HelloReply> responseObserver) {
            HelloReply reply = HelloReply.newBuilder()
                    .setMessage("Hello, " + request.getName() + "!")
                    .build();
            responseObserver.onNext(reply);
            responseObserver.onCompleted();
        }
    }
}
