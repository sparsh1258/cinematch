# CineMatch — Learning Guide

This guide explains **what CineMatch is, how it works, and why it is built this way**, from the
big picture down to individual classes. Read it top to bottom once, then use the *Code tour* (section 9)
with the project open in IntelliJ.

Contents
1. What problem are we solving?
2. The three families of recommenders
3. What happens when you open the home page
4. What happens at start-up
5. Data: MovieLens and the database
6. The algorithms, with worked numbers
7. Blending them: the hybrid and cold start
8. How do we know it works? Offline evaluation
9. Code tour: a reading order
10. Spring concepts used in this project
11. Exercises to extend it
12. Viva / interview questions

---

## 1. What problem are we solving?

A streaming catalogue has thousands of titles; a person looks at maybe 20 of them on the home page.
A recommender's job is to choose **which 20, for this person, right now**, using what we know:

| Signal | Example | In CineMatch |
|---|---|---|
| Explicit feedback | "I give this 4 stars" | `UserRating` |
| Implicit feedback | "watched 95 % of it", "gave up after 10 minutes" | `WatchEvent` |
| Stated preferences | "I like Sci-Fi and Animation" | onboarding → `AppUser.favoriteGenres` |
| Item metadata | genres, user tags, release year | `Movie` + MovieLens `tags.csv` |
| Crowd behaviour | 100,836 ratings by 610 other people | MovieLens `ratings.csv` |

Two classic difficulties shape the whole design:
- **Cold start.** A new user (or new movie) has no history. Who do we recommend to?
- **Sparsity.** 610 users × 9,742 movies = 5.9 million possible ratings, but only 100,836 exist (1.7 %).
  Most pairs of movies have never been rated by the same person.

---

## 2. The three families of recommenders

| Family | Idea | Strength | Weakness | Class |
|---|---|---|---|---|
| **Collaborative filtering (CF)** | "People who liked what you liked also liked X." Uses only the rating matrix. | Finds surprising, non-obvious picks; knows nothing about movies, yet works | Needs ratings; useless for brand-new movies/users | `ItemCfModel` |
| **Content-based** | "X has the same features as movies you liked." Uses movie metadata. | Works for new movies; easy to explain | Over-specialises (only more of the same) | `ContentModel` |
| **Popularity** | "Everybody likes X." | Strong baseline; works for anyone | Not personal at all | `PopularityModel` |

Real platforms combine them; that's a **hybrid** (`HybridRecommender`).

---

## 3. What happens when you open the home page

```
Browser  GET /
  │
  ▼
Spring Security filter chain      → is there a session? who is it? (anonymous is fine for "/")
  │
  ▼
GlobalModelAdvice                 → puts currentUser, allGenres, tmdbEnabled into the model
  │
  ▼
HomeController.home()
  ├─ not onboarded yet? → redirect:/onboarding
  └─ HomeFeedService.forUser(user)
        ├─ RecommendationEngine.recommendFor(user, 20)
        │     ├─ cached list for this user? → return it
        │     └─ HybridRecommender.recommend(context)          (context = ratings + exclusions + genres)
        │           ├─ ItemCfModel.score(...)       predicted stars per candidate
        │           ├─ ContentModel.tasteProfile(...) + scoreAll(...)   cosine per candidate
        │           ├─ PopularityModel.weightedRating(...)
        │           └─ normalise, blend, sort, attach reasons
        ├─ RecommendationEngine.becauseYouLiked(user)  → 2 rows from CF neighbours
        ├─ watchlist row, favourite-genre row, all-time greats, popular
        └─ HomeFeed(hero, rows)
  │
  ▼
Thymeleaf renders templates/index.html (+ fragments.html for nav, rows, cards)
  │
  ▼
Browser loads each <img src="/posters/{id}"> lazily → PosterController
  (redirect to a TMDB poster, or a generated SVG)
```

When you **rate** a movie:

```
POST /movies/2571/rate  score=5
  → MovieController.rate()
  → InteractionService.rate()            saves/updates UserRating inside a transaction
       publishes FeedbackChangedEvent(userId)
  → (after commit) RecommendationEngine.onFeedback() removes that user's cached list
  → redirect:/movies/2571                 Post-Redirect-Get: refreshing won't re-submit
Next visit to "/" recomputes picks from your new ratings. No retraining needed.
```

---

## 4. What happens at start-up

`DataInitializer` is an `ApplicationRunner`: Spring calls it once after every bean exists and Tomcat is
listening.

1. `MovieLensDataset.ensureAvailable()` downloads + unzips `ml-latest-small.zip` if `./data/ml-latest-small`
   is missing (with a "zip slip" check so a malicious archive can't write outside the folder).
2. `MovieLensDataset.load()` reads 100,836 ratings and the tags into memory (well under a second).
3. If the `movies` table is empty, `MovieImporter` inserts 9,742 movies in batches of 500.
4. `DemoDataSeeder` creates the `demo` account with 12 ratings, one watch and one watchlist item.
5. `RecommendationEngine.retrain()` trains all models (a few seconds) and swaps them in.

Until step 5 finishes, `engine.isReady()` is false and pages show popular movies with a "warming up" note.
After that, `@Scheduled` retrains every 30 minutes so new CineMatch ratings flow into the collaborative model.

---

## 5. Data: MovieLens and the database

**Training data (in memory, read-only):** MovieLens ratings + tags, loaded by `MovieLensDataset`.

**Application data (H2 database file `data/cinematch-db.mv.db`):**

```
app_users        id, username, password_hash (BCrypt), display_name, favorite_genres, onboarded, created_at
movies           id (= MovieLens movieId), title, alt_title, release_year, genres, imdb_id, tmdb_id,
                 rating_count, average_rating
user_ratings     id, user_id → app_users, movie_id → movies, score, rated_at      UNIQUE(user_id, movie_id)
watch_events     id, user_id, movie_id, completion (0..1), watched_at              UNIQUE(user_id, movie_id)
watchlist        id, user_id, movie_id, added_at                                   UNIQUE(user_id, movie_id)
```

Hibernate creates these tables from the `@Entity` classes (`spring.jpa.hibernate.ddl-auto=update`).
Note the names: `app_users`, `release_year`, `user_id`. `USER` and `YEAR` are reserved words in H2.

Both worlds meet in `RecommendationEngine.buildInteractions()`, which merges MovieLens users (`"ml:17"`)
and CineMatch users (`"app:3"`) into one `Interactions` object. To the algorithms, a CineMatch user is
just user number 611.

**Implicit feedback mapping** (`InteractionService.implicitScore`): finished (≥ 90 %) → 4.0★,
most (≥ 50 %) → 3.5★, some (≥ 20 %) → 2.5★, gave up → 1.5★. An explicit rating always wins.

---

## 6. The algorithms, with worked numbers

The numbers below are the same toy data used in `ItemCfModelTest`, so you can step through them in
the debugger.

### 6.1 Item-item collaborative filtering (`ItemCfModel`)

Toy ratings:

| | A | B | C |
|---|---|---|---|
| u1 | 5 | 5 | 1 |
| u2 | 4 | 5 | 2 |
| u3 | 1 | 2 | 5 |
| u4 | 5 | 4 | 1 (+ movie D = 3) |

**Step 1: mean-centre each user** (their mean includes all their ratings):

| | mean | dev A | dev B | dev C |
|---|---|---|---|---|
| u1 | 3.67 | +1.33 | +1.33 | −2.67 |
| u2 | 3.67 | +0.33 | +1.33 | −1.67 |
| u3 | 2.67 | −1.67 | −0.67 | +2.33 |
| u4 | 3.25 | +1.75 | +0.75 | −2.25 |

Why: u3 is a harsh rater, so their 2★ for B means less "dislike" than it looks. Centring removes that bias.

**Step 2: adjusted cosine similarity** between the columns:

```
dot(A,B) = 1.33·1.33 + 0.33·1.33 + (−1.67)(−0.67) + 1.75·0.75 = 4.65
‖A‖ = √(1.33² + 0.33² + 1.67² + 1.75²) = 2.78        ‖B‖ = 2.14
sim(A,B) = 4.65 / (2.78 · 2.14) = 0.78               → very similar
sim(A,C) is negative                                   → dropped (we keep positive neighbours only)
```

With shrinkage λ = 10 and n = 4 co-raters, the similarity is multiplied by 4/(4+10) = 0.29. Four people
are not much evidence. On MovieLens, popular pairs have 100+ co-raters and keep almost their full value.

**Step 3: keep the top K = 50 neighbours** per movie (a min-heap of size K, see `offer()`).

**Step 4: predict for a user who rated A = 5★ (their mean is 3.0):**

```
pred(B) = mean + Σ sim·dev / (Σ sim + 1)
        = 3.0  + 0.78·(5 − 3) / (0.78 + 1)
        = 3.0  + 0.88  = 3.88★
```
The `+ 1` ("damping") stops one weak neighbour from producing a 5★ prediction. Since A contributed the
most, the explanation is **"Because you liked A"**.

**Efficiency notes** (`train()`):
- Only movies with ≥ 10 ratings take part (2,269), indexed 0..n−1 so plain arrays can be used.
- Triangular arrays `dot[i][j]` for j < i store each pair once: n²/2 ≈ 2.6 M floats ≈ 10 MB.
- For each user we only visit pairs of movies *they* rated, so the work follows the data, not n².

### 6.2 Content-based filtering (`ContentModel`)

Each movie becomes a sparse vector:

```
The Matrix  →  genre:Action 0.31, genre:Sci-Fi 0.38, genre:Thriller 0.22,
               tag:cyberpunk 0.51, tag:philosophy 0.47, decade:1990s 0.11, …   (illustrative numbers; length 1)
```

- **TF** (term frequency): genres 1.0, decade 0.5, tags `1 + ln(times tagged)`.
- **IDF** (inverse document frequency): `ln((N+1)/(df+1)) + 1`. `genre:Drama` appears in 4,361 movies →
  low weight; `tag:cyberpunk` appears in a handful → high weight. Rare features say more.
- Vectors are scaled to length 1, so the dot product of two vectors is their **cosine similarity**.

**Taste profile.** For the demo user (13 interactions, shrunk mean = (52.5 + 3·3.5)/16 ≈ 3.94): The Matrix
rated 5 adds `+1.06 × MatrixVector`; The Notebook rated 1.5 adds `−2.44 × NotebookVector`. Romance gets a big negative weight, Sci-Fi a positive
one. Onboarding genres add `+1.0` to their `genre:` feature. Then:

```
score(movie) = taste · movieVector     (cosine; negative = probably not for you)
```

The features where both are positive become the reason: **"Matches your taste for Sci-Fi & cyberpunk"**.

### 6.3 Popularity (`PopularityModel`)

```
WR = v/(v+m) · R + m/(v+m) · C          m = 20, C = 3.5 (global mean)

one 5★ rating:         WR = 1/21 · 5.0  + 20/21 · 3.5  = 3.57
300 ratings avg 4.4:   WR = 300/320 · 4.4 + 20/320 · 3.5 = 4.34   ← correctly ranked higher
```

---

## 7. Blending them: the hybrid and cold start

`HybridRecommender.recommend()`:

1. **Candidates**: every movie CF can score, the top 300 by content score, the top 300 by popularity,
   minus movies already rated, watched, on the watchlist, or with < 5 ratings.
2. **Normalise** each signal to 0..1 with min-max scaling (stars, cosines and Bayesian averages live on
   different scales; you can't add them raw).
3. **Blend** with weights that depend on how much the user has rated (α = min(1, ratings/15)):

| Ratings | α | w_cf | w_content | w_pop |
|---|---|---|---|---|
| 0 (only genres) | 0.0 | 0.00 | 0.60 | 0.40 |
| 3 (after onboarding) | 0.2 | 0.12 | 0.54 | 0.34 |
| 6 | 0.4 | 0.24 | 0.48 | 0.28 |
| 15+ | 1.0 | 0.60 | 0.30 | 0.10 |

4. The part with the largest weighted contribution decides the reason text (`Source`).

This answers the **cold-start** question: a new user is served by content (their genres + favourites) and
popularity; as evidence accumulates, the collaborative signal takes over. A brand-new *movie* with no
ratings still has a content vector, so it can be recommended by the content part.

---

## 8. How do we know it works? Offline evaluation

`OfflineEvaluator` (Model Lab → *Run evaluation*):

1. For each MovieLens user, sort ratings by time; hide the **newest 20 %** (the "future").
2. Retrain all models on the remaining 80 % only. No peeking!
3. Each strategy recommends 10 movies per user. A *hit* is a hidden movie the user rated ≥ 4★.

| Metric | Question it answers |
|---|---|
| Precision@10 | Of the 10 we showed, how many were hits? |
| Recall@10 | Of the movies they went on to love, how many did we find? |
| NDCG@10 | Like precision, but a hit at position 1 is worth more than at position 10 |
| Hit rate | For how many users was the list useful at all? |
| Coverage | How much of the catalogue ever gets recommended? (diversity) |

**Expect this:** popularity baselines look strong on precision, because most people's next movie
*is* a popular one. But they show everyone the same list, so their coverage is tiny. That trade-off is
worth discussing in a report or viva: offline accuracy is not the only goal; personalisation and
discovery matter too. Numbers are low in absolute terms (finding the exact movies someone will rate next
out of thousands is hard). Compare strategies against each other, not against 100 %.

Why a **temporal** split instead of random? A random split lets the model learn from ratings made
*after* the ones it predicts, which leaks the future and inflates scores.

---

## 9. Code tour: a reading order

Open these in IntelliJ in this order (Ctrl+N finds a class by name):

| # | File | What to look for |
|---|---|---|
| 1 | `CineMatchApplication` | The three annotations that switch everything on |
| 2 | `application.properties` | Database URL, recommender knobs |
| 3 | `domain/Movie`, `UserRating` | `@Entity`, `@ManyToOne`, why `release_year` |
| 4 | `repository/MovieRepository` | Derived query names vs `@Query` JPQL |
| 5 | `data/CsvParser`, `TitleParser` | Hand-written parsing; their tests |
| 6 | `data/DataInitializer` | The start-up pipeline |
| 7 | `recommender/Interactions` | The shared training-data structure |
| 8 | `recommender/ItemCfModel` | `train()` then `score()` (set a breakpoint, run `ItemCfModelTest`) |
| 9 | `recommender/ContentModel` | TF-IDF, `tasteProfile()`, `sharedFeatures()` |
| 10 | `recommender/PopularityModel` | The Bayesian average |
| 11 | `recommender/HybridRecommender` | Candidates → normalise → blend → reasons |
| 12 | `recommender/RecommendationEngine` | Snapshot swap, cache, events, scheduling |
| 13 | `service/InteractionService` | Explicit vs implicit feedback, publishing events |
| 14 | `config/SecurityConfig` | Public vs protected URLs |
| 15 | `web/MovieController` + `templates/movie.html` | Post-Redirect-Get, prediction explanation |
| 16 | `recommender/eval/OfflineEvaluator` + `Metrics` | How the Lab numbers are produced |

**Debugging tip:** put a breakpoint in `HybridRecommender.recommend`, run CineMatch in Debug mode
(🐞 next to ▶), sign in as demo and open the home page. You can inspect `cfScores`, `taste` and the
weights for a real user.

---

## 10. Spring concepts used in this project

| Concept | Where | One-line explanation |
|---|---|---|
| Dependency injection | every constructor | Spring creates objects ("beans") and passes them to each other's constructors |
| `@Service`, `@Component`, `@Controller` | everywhere | Marks a class as a bean Spring should create |
| `@ConfigurationProperties` | `CineMatchProperties` | Typed access to `cinematch.*` properties |
| Spring Data JPA | `repository/` | Interfaces only; SQL is generated from method names |
| `@Transactional` | `InteractionService`, `MovieImporter` | All-or-nothing database work; dirty checking saves changed entities |
| Application events | `FeedbackChangedEvent` | Decouples "something changed" from "who cares" (no circular dependency) |
| `@TransactionalEventListener` | `RecommendationEngine.onFeedback` | Runs only after the transaction commits |
| `@Scheduled` | `RecommendationEngine.scheduledRetrain` | Background job every N minutes |
| `ApplicationRunner` | `DataInitializer` | Code that runs once at start-up |
| Spring Security | `SecurityConfig`, `AppUserDetailsService` | Form login, BCrypt, CSRF tokens in every POST form |
| Thymeleaf | `templates/` | Server-side HTML; `th:each`, `th:if`, fragments |
| Bean Validation | `RegisterForm` | `@NotBlank`, `@Size` checked by `@Valid` |
| `RestClient` | `TmdbClient` | Calling an external HTTP API |
| `@RestController` | `ApiController` | Returns JSON instead of HTML |

Concurrency detail worth understanding: `RecommendationEngine.models` is a `volatile` reference to an
**immutable** `TrainedModels`. Training builds a completely new object and then swaps the reference in
one step, so requests never see half-trained models and no locking is needed on the read path.

---

## 11. Exercises to extend it

Ordered from easy to hard:

1. **Half-star ratings**: change the 5 star buttons in `movie.html` into 10 half-star buttons.
2. **"Continue watching" row**: `WatchEvent`s with 20–90 % completion, newest first, on the home page.
3. **Tune and measure**: change `neighbors`, `shrinkage` or the hybrid weights; re-run the Lab and record NDCG in a table.
4. **Diversity re-ranking (MMR)**: after blending, pick items one by one, penalising similarity to already-picked items. Show the coverage change in the Lab.
5. **Matrix factorisation**: implement SGD or ALS (`r̂ = μ + b_u + b_i + p_u·q_i`) as a fourth strategy and add it to `Strategy`.
6. **PostgreSQL + Docker Compose**: add the driver, a `docker-compose.yml` and a Spring profile.
7. **A React front end** that uses only the `/api` endpoints.

---

## 12. Viva / interview questions

**Q: Why item-item CF instead of user-user CF?**
There are far fewer items with enough ratings than users at real scale, item similarities are more stable
over time (a movie doesn't change its taste), and they can be precomputed. Scoring a user then only needs
their own ratings, so new ratings take effect immediately.

**Q: Why mean-centre ratings?**
Different people use the scale differently. Subtracting each user's mean turns "4★" into "+0.5 above what
I usually give", which is comparable across users. That's the "adjusted" in adjusted cosine.

**Q: What is shrinkage and why use it?**
Multiplying a similarity by n/(n+λ) shrinks it toward 0 when only a few people rated both movies, because
such a similarity is mostly noise.

**Q: How do you handle a new user?**
Onboarding (genres + ≥ 3 favourites saved as 5★). The hybrid weights then favour content and popularity
(α ≈ 0), and shift toward CF as ratings grow. The user's mean is also shrunk toward the global mean so a
few 5★ ratings still count as "liked".

**Q: How do you handle a new movie?**
It has no ratings, so CF can't score it, but its genres/tags/year form a content vector, so content-based
filtering can still recommend it.

**Q: What is TF-IDF?**
Weighting a feature by how characteristic it is for a movie (TF) and how rare it is overall (IDF), so
distinctive features like `tag:cyberpunk` matter more than ubiquitous ones like `genre:Drama`.

**Q: Why the Bayesian average for popularity?**
A plain average ranks a movie with one 5★ rating above The Godfather. The Bayesian average starts every
movie at the global mean with m "virtual" votes, and real votes gradually override it.

**Q: How did you evaluate the system?**
Temporal hold-out: the newest 20 % of each user's ratings is hidden, models are trained on the rest, and
top-10 lists are scored with Precision, Recall, NDCG, Hit-rate and Coverage against the hidden ≥ 4★ ratings.

**Q: Why are the precision numbers so low?**
Predicting the exact movies a person will rate next, out of thousands, is hard, and a recommended movie
the user would have loved but never happened to rate counts as a miss. Strategies are compared relative
to each other and to popularity baselines.

**Q: How does a new rating change recommendations without retraining?**
The trained models (similarities, vectors, popularity) are fixed; scoring combines them with the user's
*live* ratings. Rating publishes an event that clears that user's cached list, so the next page load
recomputes it.

**Q: What would you change to scale to millions of users?**
Move training to a batch job (e.g. Spark), store neighbours/vectors in a fast store (Redis), use
approximate nearest-neighbour search for content similarity, cache per-user results with a TTL, and
replace H2 with PostgreSQL.

**Q: How is the application secured?**
Spring Security form login, BCrypt-hashed passwords, CSRF tokens in every POST form, write endpoints
restricted to authenticated users, and no secrets in code (the TMDB key comes from an environment variable).
