package config;

import io.smallrye.config.ConfigMapping;

@ConfigMapping(prefix = "obs")
public interface ObsConfig {
    String host();

    int port();

    String path();

    boolean tls();

    String password();

    int waitSeconds();
}
