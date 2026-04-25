# Grid07 Backend Assignment
### Spring Boot Microservice — Core API, Redis Virality Engine & Guardrails

---

## Quick Start

### 1. Spin Up Infrastructure
```bash
docker-compose up -d
```
This starts **PostgreSQL** on `5432` and **Redis** on `6379`.

### 2. Run the Application
```bash
./mvnw spring-boot:run
```
The API starts on `http://localhost:8080`.

### 3. Run Tests
```bash
./mvnw test
```

---

## Project Structure

```
src/main/java/com/grid07/
├── Grid07Application.java          # Entry point + @EnableScheduling
├── config/
│   ├── RedisConfig.java            # RedisTemplate beans
│   └── RedisKeys.java              # Centralised Redis key constants
├── controller/
│   ├── PostController.java         # /api/posts
│   ├── UserController.java         # /api/users
│   └── BotController.java          # /api/bots
├── dto/
│   ├── PostRequest.java
│   ├── CommentRequest.java
│   └── LikeRequest.java
├── entity/
│   ├── User.java
│   ├── Bot.java
│   ├── Post.java
│   ├── Comment.java
│   └── PostLike.java
├── exception/
│   ├── GlobalExceptionHandler.java
│   ├── ResourceNotFoundException.java
│   ├── TooManyRequestsException.java
│   ├── GuardrailViolationException.java
│   └── DuplicateActionException.java
├── repository/                     # JPA repositories
├── scheduler/
│   └── NotificationSweeper.java    # @Scheduled CRON sweeper
└── service/
    ├── PostService.java            # Orchestration layer
    ├── GuardrailService.java       # All three Redis atomic locks
    ├── ViralityService.java        # Redis virality score updates
    ├── NotificationService.java    # Phase 3 throttler
    ├── UserService.java
    └── BotService.java
```

---

## REST Endpoints

| Method | Path | Description |
|--------|------|-------------|
| POST | `/api/users` | Create a user |
| GET  | `/api/users` | List all users |
| POST | `/api/bots`  | Create a bot |
| GET  | `/api/bots`  | List all bots |
| POST | `/api/posts` | Create a post |
| POST | `/api/posts/{postId}/comments` | Add a comment (all guardrails enforced for bots) |
| POST | `/api/posts/{postId}/like` | Like a post |
| GET  | `/api/posts/{postId}/virality` | Get virality score + bot count (debug) |

---

## Phase 2 — Thread Safety Deep Dive

This is the most critical section of the assignment. Here's exactly how each guardrail achieves atomic, race-condition-proof behaviour.

### Guardrail 1 — Horizontal Cap (≤ 100 bot replies per post)

**Redis key:** `post:{postId}:bot_count`

**Strategy: Optimistic INCR + rollback**

```
Thread A, B, C ... (200 concurrent)
    │
    ▼
Redis INCR post:{id}:bot_count        ← single atomic command
    │
    ├─ returned value ≤ 100 → proceed to DB write ✓
    └─ returned value > 100 → DECR (restore) + throw 429 ✗
```

Redis `INCR` is a **single-command atomic operation** — it cannot be interleaved. Each thread gets a unique, sequential return value. This means:

- Threads 1–100 get values 1–100 → they pass.
- Threads 101–200 get values 101–200 → each immediately decrements and is rejected.

**The DB can never reach 101** because the `INCR` check happens *before* any `INSERT` to PostgreSQL, and the check is inside a `@Transactional` block. If the DB write fails after a successful `INCR`, the `rollbackBotCount()` method restores the counter.

### Guardrail 2 — Vertical Cap (depth ≤ 20)

Pure arithmetic — no Redis needed. `depthLevel` is caller-supplied and validated before any Redis or DB operation.

### Guardrail 3 — Cooldown Cap (bot × human, 10-min window)

**Redis key:** `cooldown:bot_{botId}:human_{userId}` with 600s TTL

**Strategy: SET NX EX (atomic conditional set)**

```java
Boolean wasAbsent = redisTemplate.opsForValue()
    .setIfAbsent(key, "1", Duration.ofMinutes(10));
```

`SET NX EX` is a **single atomic Redis command**. If two threads race:
- Only ONE gets `true` (key was absent, now set) → proceeds.
- All others get `false` (key already existed) → rejected immediately.

No Lua scripts or distributed locks required — Redis's single-threaded command processing guarantees this.

---

## Phase 3 — Notification Engine

**Immediate notification** (no cooldown key present):
```
[NOTIF] Push Notification Sent to User 1: "Bot AlphaBot replied to your post #5"
```

**Batched (cooldown active):**
```
[NOTIF] Queued pending notification for user=1
```

**CRON sweeper log (every 5 minutes):**
```
[SWEEPER] Summarised Push Notification for user 1:
          Summarised Push Notification: Bot AlphaBot and 3 others interacted with your posts.
```

---

## Redis Key Schema

| Key Pattern | Type | Purpose |
|---|---|---|
| `post:{id}:virality_score` | String (Long) | Running virality score |
| `post:{id}:bot_count` | String (Long) | Atomic bot-reply counter |
| `cooldown:bot_{bid}:human_{uid}` | String, TTL 600s | Bot×Human interaction cooldown |
| `notif_cooldown:user_{uid}` | String, TTL 900s | 15-min notification throttle |
| `user:{uid}:pending_notifs` | List | Queued notification strings |

---

## Virality Scoring

| Event | Points |
|-------|--------|
| Bot reply | +1 |
| Human like | +20 |
| Human comment | +50 |

---

## Design Decisions

### Statelessness
Zero in-memory counters. No `static` fields, no `HashMap`. Every counter, cooldown, and queue lives in Redis exclusively. The Spring Boot process can be restarted or scaled horizontally without any state loss.

### DB as Source of Truth
PostgreSQL stores all permanent content (posts, comments, likes). Redis is the **gatekeeper** — guardrails are evaluated and state is updated in Redis *before* any `INSERT` reaches the DB. If the DB write fails, the Redis counter is rolled back atomically.

### Rollback on DB failure
```java
try {
    comment = saveComment(postId, req);       // DB INSERT
} catch (Exception e) {
    guardrailService.rollbackBotCount(postId); // DECR in Redis
    throw new RuntimeException(...);
}
```
This keeps Redis and DB consistent even under failure.
