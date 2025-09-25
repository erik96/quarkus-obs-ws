import config.ObsAction;
import config.ObsConfig;
import io.quarkus.picocli.runtime.annotations.TopCommand;
import jakarta.inject.Inject;
import picocli.CommandLine;

@TopCommand
@CommandLine.Command(
        name = "obs-cli",
        mixinStandardHelpOptions = true,
        description = "OBS WebSocket v5 CLI for recording controls."
)
public class ObsCli implements Runnable {

    @CommandLine.Option(
            names = "--action",
            required = true,
            description = "Recording action: ${COMPLETION-CANDIDATES}"
    )
    ObsAction action;

    @Inject
    ObsConfig cfg;
    @Inject ObsWsClient client;

    @Override
    public void run() {
        int code = client.doRecordingAction(cfg, action);
        System.exit(code);
    }
}
