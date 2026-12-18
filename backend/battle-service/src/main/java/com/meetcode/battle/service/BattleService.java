package com.meetcode.battle.service;

import com.meetcode.battle.config.BattleSettings;
import com.meetcode.battle.domain.BattleWinner;
import com.meetcode.battle.domain.Battles.*;
import com.meetcode.battle.exception.ApiException;
import com.meetcode.battle.matching.MatchQueue;
import com.meetcode.battle.matching.MatchQueue.Reservation;
import com.meetcode.battle.repository.BattleStore;
import com.meetcode.battle.realtime.BattleStarted;
import org.springframework.context.ApplicationEventPublisher;
import com.meetcode.common.BattleContract.*;
import com.meetcode.common.PageResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service
public class BattleService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final BattleStore store;
    private final MatchQueue queue;
    private final BattleSettings settings;
    private final ApplicationEventPublisher events;

    public BattleService(BattleStore store, MatchQueue queue, BattleSettings settings, ApplicationEventPublisher events) {
        this.store = store;
        this.queue = queue;
        this.settings = settings;
        this.events = events;
    }

    @Transactional(timeout = 10)
    public PrivateRoom createRoom(UUID user, Problem problem) {
        store.lockUsers(user);
        requireAvailable(user);
        byte[] secret = new byte[24];
        RANDOM.nextBytes(secret);
        String invitation = Base64.getUrlEncoder().withoutPadding().encodeToString(secret);
        Instant now = store.now();
        var room = new Battle(UUID.randomUUID(), State.WAITING, null, problem, now,
                now.plusSeconds(settings.roomSeconds()), null, null);
        store.insert(room, hash(invitation));
        store.addPlayer(room.id(), user, 1, now);
        return new PrivateRoom(store.view(room), invitation);
    }

    @Transactional(timeout = 10)
    public View join(UUID user, String invitation) {
        store.lockUsers(user);
        Battle room = store.invitation(hash(invitation)).orElseThrow(BattleService::missing);
        if (store.players(room.id()).contains(user)) return store.view(room);
        Instant now = store.now();
        if (room.state() != State.WAITING || !now.isBefore(room.expiresAt()))
            throw new ApiException(409, "BATTLE_ROOM_CLOSED", "Room is full, expired or closed");
        requireAvailable(user);
        store.addPlayer(room.id(), user, 2, now);
        store.activate(room.id(), now.plusSeconds(settings.durationSeconds()));
        Battle active = store.lookup(room.id(), false).orElseThrow();
        View view = store.view(active);
        events.publishEvent(BattleStarted.from(active, view.participantIds()));
        return view;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public View detail(UUID user, UUID battle) { return store.view(participant(user, battle, false)); }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ, timeout = 5)
    public PageResponse<View> history(UUID user, int page, int size) { return store.history(user, page, size); }

    @Transactional(readOnly = true, timeout = 5)
    public Admission admission(UUID id, Check check) {
        var battle = participant(check.userId(), id, false);
        if (battle.state() != State.ACTIVE || !store.now().isBefore(battle.deadline()))
            throw new ApiException(409, "BATTLE_NOT_ACTIVE", "Battle is closed for submissions");
        if (!battle.problem().id().equals(check.problemId()) || !battle.problem().languages().contains(check.language()))
            throw new ApiException(422, "BATTLE_SUBMISSION_MISMATCH", "Problem or language does not match the battle problem");
        return new Admission(id, check.userId(), battle.deadline(), battle.problem().admissionMetadata());
    }

    @Transactional(timeout = 10)
    public View cancel(UUID user, UUID id) {
        Battle battle = participant(user, id, true);
        Instant now = store.now();
        if (battle.state() == State.WAITING) {
            finish(battle, State.CANCELLED, new Result(null, null, Reason.ROOM_CANCELLED, now));
        } else if (battle.state() == State.ACTIVE && now.isBefore(battle.deadline())) {
            // A concession deliberately overrides the pending submission race while the battle is open.
            UUID opponent = store.players(id).stream().filter(player -> !player.equals(user)).findFirst().orElseThrow();
            finish(battle, State.FINISHED, new Result(opponent, null, Reason.FORFEIT, now));
        } else if (battle.state() == State.ACTIVE) {
            throw new ApiException(409, "BATTLE_AWAITING_RESULTS", "Battle is awaiting its final result");
        }
        return store.view(store.lookup(id, false).orElseThrow());
    }

    @Transactional(timeout = 10)
    public String enqueue(UUID user, int rating) {
        store.lockUsers(user);
        if (store.activeBattle(user).isPresent())
            throw new ApiException(409, "BATTLE_ALREADY_ACTIVE", "An active battle already exists");
        return queue.enqueue(user, rating);
    }

    @Transactional(timeout = 5)
    public String cancelQueue(UUID user) {
        store.lockUsers(user);
        if ("RESERVED".equals(queue.cancel(user)))
            throw new ApiException(409, "MATCH_ALREADY_RESERVED", "A match is being assigned");
        return "IDLE";
    }

    @Transactional(readOnly = true, timeout = 5)
    public QueueView queueView(UUID user) {
        var battle = store.activeBattle(user);
        return battle.map(id -> new QueueView("MATCHED", id)).orElseGet(() -> new QueueView(queue.status(user), null));
    }

    @Transactional(timeout = 10)
    public void createMatch(Reservation reservation, Problem problem) {
        store.lockMatch(reservation.id());
        store.lockUsers(reservation.first().user(), reservation.second().user());
        if (!reservation.equals(queue.reservation(reservation.id()))
                || store.lookup(reservation.id(), false).isPresent()
                || store.activeBattle(reservation.first().user()).isPresent()
                || store.activeBattle(reservation.second().user()).isPresent()) return;
        Instant now = store.now();
        var battle = new Battle(reservation.id(), State.ACTIVE, null, problem,
                now, now, now.plusSeconds(settings.durationSeconds()), null);
        store.insert(battle, null);
        store.addPlayer(battle.id(), reservation.first().user(), 1, now);
        store.addPlayer(battle.id(), reservation.second().user(), 2, now);
        events.publishEvent(BattleStarted.from(battle, List.of(reservation.first().user(), reservation.second().user())));
    }

    @Transactional(timeout = 10)
    public void releaseMatch(UUID id) {
        store.lockMatch(id);
        var pair = queue.reservation(id);
        if (pair == null) return;
        store.lockUsers(pair.first().user(), pair.second().user());
        boolean committed = store.lookup(id, false).isPresent();
        queue.release(id, !committed && store.activeBattle(pair.first().user()).isEmpty(),
                !committed && store.activeBattle(pair.second().user()).isEmpty());
    }

    @Transactional(timeout = 10)
    public void resolve(UUID id, Snapshot snapshot) {
        var battle = store.lookup(id, true).orElseThrow(BattleService::missing);
        Instant now = store.now();
        if (battle.state() == State.WAITING && !now.isBefore(battle.expiresAt())) {
            finish(battle, State.CANCELLED, new Result(null, null, Reason.ROOM_EXPIRED, now));
        } else if (battle.state() == State.ACTIVE && !now.isBefore(battle.deadline()) && snapshot != null && snapshot.sealed()) {
            List<UUID> players = store.players(id);
            if (snapshot.jobs().stream().anyMatch(job -> !eligible(battle, players, job))) {
                throw new ApiException(503, "BATTLE_SNAPSHOT_INVALID", "Battle submission snapshot is inconsistent");
            }
            snapshot.jobs().forEach(store::saveJob);
            BattleWinner.decide(snapshot.jobs(), now, battle.deadline().plusSeconds(settings.settlementSeconds()))
                    .ifPresent(result -> finish(battle, result.reason() == Reason.UNRESOLVED
                            ? State.CANCELLED : State.FINISHED, result));
        } else if (battle.state() == State.ACTIVE && !now.isBefore(battle.deadline().plusSeconds(settings.settlementSeconds()))) {
            finish(battle, State.CANCELLED, new Result(null, null, Reason.UNRESOLVED, now));
        }
    }

    @Transactional(timeout = 10)
    public void graded(UUID event, String fingerprint, Job job) {
        if (job == null) return;
        var battle = store.lookup(job.battleId(), true).orElse(null);
        if (battle != null && eligible(battle, store.players(battle.id()), job) && store.recordGraded(event, fingerprint)) {
            store.saveJob(job);
        }
    }

    private boolean eligible(Battle battle, List<UUID> players, Job job) {
        return battle.id().equals(job.battleId()) && players.contains(job.userId())
                && battle.problem().id().equals(job.problemId()) && battle.problem().version() == job.problemVersion()
                && battle.deadline() != null && job.submittedAt().isBefore(battle.deadline());
    }

    private void finish(Battle battle, State next, Result result) { store.finalizeBattle(battle, next, result); }

    private Battle participant(UUID user, UUID id, boolean lock) {
        if (!store.players(id).contains(user)) throw missing();
        return store.lookup(id, lock).orElseThrow(BattleService::missing);
    }

    private void requireAvailable(UUID user) {
        if (store.activeBattle(user).isPresent() || !"IDLE".equals(queue.status(user)))
            throw new ApiException(409, "BATTLE_PLAYER_BUSY", "Player already has an active battle or matchmaking entry");
    }

    private static ApiException missing() { return new ApiException(404, "BATTLE_NOT_FOUND", "Battle not found"); }

    private static String hash(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException("SHA-256 unavailable"); }
    }

    public record QueueView(String state, UUID battleId) {}
}
