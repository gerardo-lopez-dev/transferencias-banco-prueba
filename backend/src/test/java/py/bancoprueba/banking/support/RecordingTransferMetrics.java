package py.bancoprueba.banking.support;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import py.bancoprueba.banking.transfers.application.ports.output.TransferMetricsOutputPort;
import py.bancoprueba.banking.transfers.domain.vo.RejectionReason;

/** A fake metrics port that remembers what was recorded, as readable strings: {@code completed}, {@code rejected:X}, {@code reversed}. */
public class RecordingTransferMetrics implements TransferMetricsOutputPort {

	public final List<String> events = new ArrayList<>();

	public final List<Duration> durations = new ArrayList<>();

	@Override
	public void completed() {
		events.add("completed");
	}

	@Override
	public void rejected(RejectionReason reason) {
		events.add("rejected:" + reason);
	}

	@Override
	public void reversed() {
		events.add("reversed");
	}

	@Override
	public void recordDuration(Duration duration) {
		durations.add(duration);
	}

}
