package grpc;

import config.ConfigReader;
import grpc.greeter.GreeterGrpc;
import grpc.greeter.HelloReply;
import grpc.greeter.HelloRequest;
import io.grpc.Grpc;
import io.grpc.InsecureChannelCredentials;
import io.grpc.ManagedChannel;

import java.util.concurrent.TimeUnit;

/**
 * Real gRPC client (grpc-java + stubs generated from src/main/proto/greeter.proto — see the
 * protobuf-maven-plugin build plugin) against whatever {@code grpcHost}/{@code grpcPort} config
 * points at — an in-process embedded gRPC server, started for {@code @grpc} scenarios by
 * {@code hooks.GrpcTestInfraHooks}, by default, or a real one if pointed at it instead. See
 * CONTRIBUTING.md "GraphQL and gRPC support".
 */
public final class GrpcClient implements AutoCloseable {

    private static final int SHUTDOWN_TIMEOUT_SECONDS = 5;

    private final ManagedChannel channel;
    private final GreeterGrpc.GreeterBlockingStub blockingStub;

    public GrpcClient() {
        this(ConfigReader.get("grpcHost", "localhost"), Integer.parseInt(ConfigReader.get("grpcPort", "6565")));
    }

    public GrpcClient(String host, int port) {
        this.channel = Grpc.newChannelBuilderForAddress(host, port, InsecureChannelCredentials.create()).build();
        this.blockingStub = GreeterGrpc.newBlockingStub(channel);
    }

    public String sayHello(String name) {
        HelloReply reply = blockingStub.sayHello(HelloRequest.newBuilder().setName(name).build());
        return reply.getMessage();
    }

    @Override
    public void close() {
        try {
            channel.shutdown().awaitTermination(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
