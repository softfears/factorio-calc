package com.factorioplanner.world;

import com.factorioplanner.common.BusyException;
import com.factorioplanner.world.WorldService.Stage;
import com.factorioplanner.world.WorldService.WorldStatus;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@Timeout(30)
class WorldServiceTest {

    private static final WorldCensus CENSUS = new Worlds().recipe("iron-plate", 3.2, List.of("iron-ore"), List.of("iron-plate")).build();

    @Mock
    private GameLibrary library;
    @Mock
    private GameRunner runner;
    @Mock
    private WorldRepository repository;
    private WorldService service;

    @BeforeEach
    void setUp() {
        service = new WorldService(library, runner, repository, null, null, null, null, Clock.systemUTC());
        lenient().when(repository.titles()).thenReturn(List.of());
    }

    @AfterEach
    void stop() {
        service.stop();
    }

    private WorldStatus upload() throws IOException {
        ByteArrayOutputStream level = new ByteArrayOutputStream();
        try (DeflaterOutputStream packed = new DeflaterOutputStream(level)) {
            packed.write(WorldFilesTest.header(2, 1, 28, "base"));
        }
        ByteArrayOutputStream save = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(save)) {
            zip.putNextEntry(new ZipEntry("world/level.dat0"));
            zip.write(level.toByteArray());
        }
        return service.add("C:\\saves\\world.zip", new ByteArrayInputStream(save.toByteArray()));
    }

    /** The game is played until the test lets it end or the work is interrupted. */
    private CompletableFuture<Path> playUntil(CountDownLatch end) throws Exception {
        CompletableFuture<Path> playing = new CompletableFuture<>();
        when(runner.run(any(), any(), any(), any())).thenAnswer(call -> {
            playing.complete(call.getArgument(2));
            end.await();
            return CENSUS;
        });
        return playing;
    }

    @Test
    void aWorldThatWasReadIsKept() throws Exception {
        when(runner.run(any(), any(), any(), any())).thenReturn(CENSUS);
        WorldStatus world = upload();

        verify(repository, timeout(10_000)).save(any());
        assertThat(world.name()).isEqualTo("world");
        while (!service.list().isEmpty()) {
            Thread.sleep(5);
        }
    }

    /** It used to come back to the list when its game ended. */
    @Test
    void aWorldRemovedWhileItIsReadStaysRemovedAndItsGameEnds() throws Exception {
        CompletableFuture<Path> playing = playUntil(new CountDownLatch(1));
        WorldStatus world = upload();
        Path save = playing.get();

        service.delete(world.id());
        assertThat(service.list()).isEmpty();

        // The next one begins only when the first game has ended.
        CompletableFuture<Path> next = new CompletableFuture<>();
        doAnswer(call -> {
            next.complete(call.getArgument(2));
            return CENSUS;
        }).when(runner).run(any(), any(), any(), any());
        upload();
        next.get();
        assertThat(save).doesNotExist();
        verify(repository, never()).save(argThat(entry -> entry.id.equals(world.id())));
    }

    @Test
    void tooManyWorldsAreRefusedAndARemovedOneGivesItsPlaceBack() throws Exception {
        playUntil(new CountDownLatch(1));
        upload();
        while (service.list().getFirst().stage() == Stage.WAITING) {
            Thread.sleep(5);
        }
        WorldStatus waiting = null;
        for (int i = 0; i < 5; i++) {
            waiting = upload();
        }
        assertThatThrownBy(this::upload).isInstanceOf(BusyException.class);
        assertThat(service.list()).hasSize(6);

        service.delete(waiting.id());
        upload();
        assertThat(service.list()).hasSize(6);
    }

    @Test
    void stoppingClearsWaitingWorldsAndInterruptsTheActiveRead() throws Exception {
        CompletableFuture<Path> playing = playUntil(new CountDownLatch(1));
        upload();
        Path active = playing.get();
        upload();
        upload();

        service.stop();

        assertThat(service.list()).isEmpty();
        while (java.nio.file.Files.exists(active)) {
            Thread.sleep(5);
        }
        verify(repository, never()).save(any());
    }

    @Test
    void anErrorDoesNotLeaveAWorldBeingReadForever() throws Exception {
        when(runner.run(any(), any(), any(), any())).thenThrow(new StackOverflowError());
        upload();
        while (service.list().getFirst().stage() != Stage.FAILED) {
            Thread.sleep(5);
        }
        assertThat(service.list().getFirst().problem()).contains("nieoczekiwany błąd");
    }

    @Test
    void aFileThatIsNotASaveLeavesNothingBehind() throws IOException {
        assertThatThrownBy(() -> service.add("photo.zip", new ByteArrayInputStream(new byte[]{1, 2, 3}))).hasMessageContaining("odczytać");
        assertThat(service.list()).isEmpty();
    }
}
