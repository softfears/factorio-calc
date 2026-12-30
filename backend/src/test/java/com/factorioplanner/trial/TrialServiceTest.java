package com.factorioplanner.trial;

import com.factorioplanner.calculation.ProductionCalculator;
import com.factorioplanner.common.BusyException;
import com.factorioplanner.construction.ConstructedFactory.Edge;
import com.factorioplanner.construction.ConstructedFactory.Port;
import com.factorioplanner.construction.DesignedPace;
import com.factorioplanner.gamedata.DatasetRegistry;
import com.factorioplanner.trial.TrialController.TrialRequest;
import com.factorioplanner.trial.TrialStatus.Stage;
import com.factorioplanner.world.GameLibrary;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;

import static com.factorioplanner.support.Datasets.VANILLA_2;
import static com.factorioplanner.support.Plans.plan;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Timeout(30)
class TrialServiceTest {

    private static final String RED = "automation-science-pack";
    private static final TrialRequest REQUEST = new TrialRequest(plan(VANILLA_2).perMinute(RED, 60).build(), "0abc",
            List.of(new Port("iron-ore", true, 10, 3, 0, Edge.NORTH), new Port(RED, false, 1, 5, 20, Edge.SOUTH)), List.of(), 1, false, Supply.FULL);

    @Mock
    private GameLibrary library;
    @Mock
    private TrialRunner runner;
    @Mock
    private DatasetRegistry datasets;
    private TrialService service;

    @BeforeEach
    void setUp() {
        when(datasets.get(any())).thenReturn(VANILLA_2);
        service = new TrialService(library, runner, datasets, new ProductionCalculator(new DesignedPace()), new TrialProperties(10, Duration.ofMinutes(1), 3));
    }

    @AfterEach
    void stop() {
        service.stop();
    }

    @Test
    void anErrorDoesNotLeaveATrialRunningForever() throws Exception {
        when(runner.run(any(), any(), any(), any(), anyBoolean(), any())).thenThrow(new StackOverflowError());
        TrialStatus trial = service.start(REQUEST);
        while (service.get(trial.id()).stage() != Stage.FAILED) {
            Thread.sleep(5);
        }
        assertThat(service.get(trial.id()).problem()).contains("nieoczekiwany błąd");
    }

    @Test
    void aFullQueueRefusesATrialUntilOneIsStopped() throws Exception {
        CountDownLatch playing = new CountDownLatch(1);
        when(runner.run(any(), any(), any(), any(), anyBoolean(), any())).thenAnswer(call -> {
            playing.countDown();
            new CountDownLatch(1).await();
            return null;
        });
        service.start(REQUEST);
        playing.await();
        TrialStatus waiting = null;
        for (int i = 0; i < 10; i++) {
            waiting = service.start(REQUEST);
        }
        assertThatThrownBy(() -> service.start(REQUEST)).isInstanceOf(BusyException.class);
        service.stop(waiting.id());
        assertThat(service.start(REQUEST).stage()).isEqualTo(Stage.WAITING);
    }
}
