@api @grpc @smoke
Feature: gRPC API support

  Calls an embedded gRPC Greeter service (hooks.GrpcTestInfraHooks, stubs generated from
  src/main/proto/greeter.proto) via grpc.GrpcClient — see CONTRIBUTING.md "GraphQL and gRPC
  support".

  Scenario: Calling SayHello returns a greeting with the given name
    When a gRPC SayHello call is made with name "World"
    Then the gRPC greeting should be "Hello, World!"
