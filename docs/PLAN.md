# CineMatch — Project Plan

A personalized movie / OTT recommendation platform written in Java.
Users sign up, tell us what they like, rate and "watch" movies, and get a
home page of recommendation rows that explain *why* each movie was picked.

---

## 1. Goals

| # | Goal | How we know it's done |
|---|------|-----------------------|
| G1 | Personalized home page for every signed-in user | "Top picks for you" row changes after rating a few movies |
| G2 | Works for brand-new users (cold start) | Onboarding (genres + 3 favourites) produces sensible picks immediately |
| G3 | Every recommendation is explainable | Each card shows a reason: "Because you liked *Toy Story*" |
| G4 | Recommendation quality is *measured*, not guessed | Model Lab page reports Precision@10, Recall@10, NDCG@10 on held-out MovieLens data |
| G5 | Opens and runs from IntelliJ with one click | `File > Open` → pick folder → green ▶ on the *CineMatch* run config |
| G6 | OTT flavour | Watchlist, "I watched it" progress, optional "Where to stream" (TMDB) |

Out of scope (listed under *Future work*): real video streaming, payments,
mobile apps, deep-learning models, multi-node deployment.

---

## 2. Tech stack (and why)

| Concern | Choice | Why |
|---|---|---|
| Language | **Java 21** | LTS; records, text blocks, `var`, switch expressions |
| Framework | **Spring Boot 3.5** | Same stack as your MyUniEvents project; industry standard |
| Web UI | **Thymeleaf** server-side templates + small vanilla JS | Everything stays in Java; no separate React build |
| Persistence | **Spring Data JPA + H2 (file mode)** | Zero install; DB file lives in `./data/`. Swap to PostgreSQL by changing 3 properties |
| Security | **Spring Security** form login + BCrypt | Real authentication, CSRF protection |
| ML / recommender | **Plain Java** (no ML library) | You can read every line of the algorithm — best for learning and viva |
| Metadata (optional) | **TMDB API** via Spring `RestClient` | Posters + "where to stream" per region (India by default) |
| Build | **Maven** (IntelliJ's bundled Maven) | IntelliJ imports `pom.xml` automatically |
| Tests | **JUnit 5** | Unit tests for parsing, similarity math and metrics |

---

## 3. Data

**MovieLens `ml-latest-small`** (GroupLens, University of Minnesota) — downloaded
on first run into `./data/ml-latest-small/` (git-ignored; the licence forbids
redistribution).

| File | Rows | Used for |
|---|---|---|
| `movies.csv` | 9,742 | Catalogue: id, title (+year), genres |
| `ratings.csv` | 100,836 | Training data: 610 users × 0.5–5★ ratings |
| `tags.csv` | 3,683 | Content features ("pixar", "time travel", …) |
| `links.csv` | 9,742 | IMDb / TMDB ids for links & posters |

Facts that shaped the design (measured on the real files):
- global mean rating = **3.50**
- only **2,269** movies have ≥ 10 ratings → the collaborative model only
  learns similarities between those (a 2,269 × 2,269 triangular matrix ≈ 10 MB)
- every MovieLens user has ≥ 20 ratings → good for offline evaluation
- 1,071 titles carry an alternate title, 1,913 use the "Title, The" style → a
  title parser normalises them ("The Usual Suspects")

---

## 4. Architecture

```
 Browser ──HTTP──▶ Spring MVC controllers (web/)
                     │            │
                     ▼            ▼
          services (service/)   RecommendationEngine (recommender/)
          users, feedback,        │  holds an immutable ModelSnapshot:
          catalogue, TMDB         │   • ItemCfModel      (collaborative)
                     │            │   • ContentModel     (TF-IDF content)
                     ▼            │   • PopularityModel  (Bayesian average)
          Spring Data JPA ◀───────┘  HybridRecommender blends the three
          (repository/)                │
                     │                 ▼
                     ▼          MovieLensDataset (data/) — ratings + tags in RAM
             H2 database file
```

**Key idea — "train offline, score online".**
Heavy work (item–item similarities, TF-IDF vectors) is done once at start-up
and every 30 minutes in the background. Scoring one user only needs that
user's *live* ratings, so a new rating changes recommendations instantly
without retraining.

Cross-component flow when a user rates a movie:

```
MovieController.rate()
  → InteractionService.rate()           saves UserRating, publishes FeedbackChangedEvent
  → RecommendationEngine.onFeedback()   evicts that user's cached recommendations
  → next page load recomputes picks from the current ModelSnapshot
```

---

## 5. Domain model (JPA entities)

```
AppUser (app_users)            Movie (movies)                  
 id, username, passwordHash     id (= MovieLens movieId)       
 displayName, favoriteGenres    title, altTitle, releaseYear   
 onboarded, createdAt           genres "A|B|C", imdbId, tmdbId 
                                ratingCount, averageRating     
        │ 1                          │ 1
        │                            │
        ▼ n                          ▼ n
 UserRating (user_ratings)   — score 0.5..5, ratedAt      (explicit feedback)
 WatchEvent (watch_events)   — completion 0..1, watchedAt (implicit feedback)
 WatchlistItem (watchlist)   — addedAt
```

MovieLens's 100k historical ratings are **not** copied into the database; they
are training data loaded into memory by `MovieLensDataset`. The database holds
the catalogue and everything *your* users do.

---

## 6. Recommendation algorithms

All three models are trained from one `Interactions` object
(user → {movie → rating}) that merges MovieLens users (`ml:17`) and
CineMatch users (`app:3`).

### 6.1 Item-item collaborative filtering (`ItemCfModel`)
1. Keep movies with ≥ 10 ratings (2,269 items).
2. Mean-centre each user's ratings: `dev = rating − userMean`
   (so a harsh rater's 3★ and a generous rater's 4★ can mean the same thing).
3. Adjusted-cosine similarity for every pair of movies *i*, *j*:
   `sim(i,j) = Σu dev(u,i)·dev(u,j) / (‖dev(·,i)‖ · ‖dev(·,j)‖) × n/(n+λ)`
   where *n* = number of co-raters and λ = 10 shrinks similarities that rest on
   few people.
4. Keep the top 50 positive neighbours per movie.
5. **Scoring** a user: for each movie *j* that neighbours something they rated,
   `pred(j) = userMean + Σ sim(i,j)·dev(i) / (Σ |sim(i,j)| + 1)`.
   The `+1` damps predictions backed by very little evidence.
   The neighbour with the biggest positive contribution becomes the reason
   ("Because you liked *Inception*").
6. New users: `userMean` is shrunk toward the global mean
   (`(Σr + 3·3.5)/(n + 3)`) so three 5★ favourites still produce positive
   deviations.

### 6.2 Content-based filtering (`ContentModel`)
1. Features per movie: `genre:Sci-Fi`, `tag:time travel`, `decade:1990s`.
2. TF-IDF weights (rare features count more), vectors L2-normalised.
3. User taste vector = Σ (rating − userMean) · movieVector + onboarding genres.
   Dislikes subtract.
4. Score = cosine(taste, movie). Reason = the strongest shared features
   ("Matches your taste for Sci-Fi & twist ending").
5. Works for movies nobody has rated yet → solves *item* cold start.

### 6.3 Popularity (`PopularityModel`)
IMDb-style Bayesian average: `WR = v/(v+m)·R + m/(v+m)·C` with m = 20 votes,
C = 3.5. Stops a movie with one 5★ rating from topping the chart.
Used for anonymous visitors and as a safety net.

### 6.4 Hybrid (`HybridRecommender`)
Each model's scores are min-max normalised to 0..1 over the candidate set,
then blended with weights that **shift as the user rates more**
(α = min(1, ratings/15)):

| | Collaborative | Content | Popularity |
|---|---|---|---|
| new user (α = 0) | 0.00 | 0.60 | 0.40 |
| established (α = 1) | 0.60 | 0.30 | 0.10 |

Already-rated, already-watched and obscure movies (< 5 ratings) are excluded.
The component that contributed most to a movie's score supplies its reason.

### 6.5 Offline evaluation (`OfflineEvaluator`)
- For each MovieLens user, sort ratings by time; the **latest 20 %** become the
  test set (simulates "predict what they watch next").
- Train every model on the remaining 80 %.
- For each user, recommend 10 movies; "relevant" = test movies rated ≥ 4★.
- Report Precision@10, Recall@10, NDCG@10, Hit-rate@10 and catalogue coverage
  for: Most popular · Top rated · Content · Item-CF · Hybrid.

---

## 7. Pages & endpoints

| Route | Who | What |
|---|---|---|
| `GET /` | all | Hero banner + rows. Signed-in: *Top picks*, *Because you liked X*, *Your watchlist*, *Top in your genre*, *Popular*, *Top rated*. Anonymous: popular / top-rated / genre rows |
| `GET /browse` | all | Search by title, filter by genre, sort, paginate |
| `GET /movies/{id}` | all | Details, your rating, watchlist, "I watched it", predicted rating + why, *More like this*, where to stream |
| `POST /movies/{id}/rate · /watchlist · /watched` | user | Feedback (Post-Redirect-Get) |
| `GET/POST /register`, `GET /login`, `POST /logout` | all | Accounts |
| `GET /onboarding` → `/onboarding/movies` → `POST /onboarding` | user | Pick genres, then ≥ 3 favourite movies |
| `GET /watchlist`, `GET /profile` | user | Watchlist; ratings, history, taste profile |
| `GET /lab`, `POST /lab/evaluate`, `POST /lab/retrain` | all / user | Model stats, metrics table, retrain |
| `GET /posters/{id}` | all | TMDB poster redirect, or a generated SVG poster |
| `GET /api/movies`, `/api/movies/{id}/similar`, `/api/me/recommendations` | all / user | JSON REST API |

---

## 8. Project layout

```
cinematch/
├─ pom.xml                      Maven build (Spring Boot 3.5, Java 21)
├─ .run/CineMatch.run.xml       IntelliJ run configuration (▶ button)
├─ README.md                    How to open & run in IntelliJ
├─ docs/PLAN.md                 this file
├─ docs/GUIDE.md                learning guide / code tour / viva questions
├─ data/                        (git-ignored) MovieLens files + H2 database
└─ src/
   ├─ main/java/com/cinematch/
   │  ├─ CineMatchApplication.java
   │  ├─ config/       SecurityConfig, CineMatchProperties
   │  ├─ domain/       Movie, AppUser, UserRating, WatchEvent, WatchlistItem
   │  ├─ repository/   Spring Data interfaces
   │  ├─ data/         CsvParser, TitleParser, MovieLensDataset, MovieImporter, DataInitializer
   │  ├─ recommender/  Interactions, ItemCfModel, ContentModel, PopularityModel,
   │  │                HybridRecommender, RecommendationEngine, RatingMath, records
   │  ├─ recommender/eval/  OfflineEvaluator, Metrics, EvaluationReport
   │  ├─ service/      UserService, InteractionService, CatalogService, HomeRowsService,
   │  │                TmdbClient, CurrentUserService, PosterService
   │  └─ web/          controllers + view models + REST API
   ├─ main/resources/
   │  ├─ application.properties
   │  ├─ templates/    Thymeleaf pages + fragments.html
   │  └─ static/       css/app.css, js/app.js
   └─ test/java/com/cinematch/   JUnit tests
```

---

## 9. Build order (milestones)

1. **Scaffold** — `pom.xml`, application class, properties, IntelliJ run config, `.gitignore`.
2. **Data layer** — entities, repositories, CSV + title parsing, dataset download/load, movie import, demo user seed.
3. **Recommender** — interactions, three models, hybrid blend, engine with background retraining and per-user cache, offline evaluator.
4. **Web** — security, services, controllers, Thymeleaf templates, CSS/JS, generated posters, REST API, optional TMDB.
5. **Tests** — CSV/title parsing, similarity on a toy matrix, metric formulas, hybrid weighting.
6. **Teach** — `docs/GUIDE.md` + visual explainer.

---

## 10. Risks & decisions

| Risk / decision | Handling |
|---|---|
| No JDK on this PC; you chose "no installs" | Code is written carefully but **was not compiled here**. First run in IntelliJ: let it download JDK 21, then run tests. |
| Dataset download blocked (Windows didn't trust grouplens.org's certificate chain during setup) | Data was downloaded once into `./data/`; the app only downloads if the folder is missing, and prints manual steps if that fails |
| Start-up training takes a few seconds | Pages fall back to popularity until the first model snapshot is ready |
| H2 reserved words (`user`, `year`, `value`) | Columns are named `user_id`, `release_year`, etc. |
| TMDB needs a personal API key | Optional: set env var `TMDB_API_KEY`; without it, posters are generated SVGs |

---

## 11. Future work (ideas for extending the project)

- Matrix factorisation (ALS / SGD) and compare against item-CF in the Lab
- Diversity re-ranking (MMR) so one genre doesn't dominate a row
- PostgreSQL + Docker Compose profile; Redis cache for recommendations
- "Continue watching" row from partial `WatchEvent`s
- A/B testing two hybrid weightings with click-through tracking
- React or mobile front-end consuming the existing `/api` endpoints
