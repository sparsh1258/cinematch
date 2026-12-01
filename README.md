# CineMatch 🎬

A personalized movie / OTT recommendation platform written in **Java 21 + Spring Boot 3.5**.

Sign up, pick a few genres and favourite movies, then rate, "watch" and save titles. The home page
builds rows such as **Top picks for you**, **Because you liked _Inception_** and **Top Sci-Fi picks**,
and every recommendation explains *why* it was chosen. A built-in **Model Lab** measures how good the
recommendations are on real MovieLens data.

| | |
|---|---|
| Recommender | Hybrid of **item-item collaborative filtering**, **TF-IDF content-based filtering** and a **Bayesian popularity** baseline, written in plain Java (no ML library) |
| Cold start | Onboarding (genres + 3 favourites); weights shift from content → collaborative as you rate more |
| OTT signals | Explicit ratings, implicit "watched 95 %" feedback, watchlist |
| Evaluation | Temporal hold-out split, Precision / Recall / NDCG / Hit-rate @10, catalogue coverage |
| Data | MovieLens `ml-latest-small`: 9,742 movies, 100,836 ratings, 610 users |
| Extras | JSON REST API, generated SVG posters, optional TMDB posters + "where to stream" (India by default) |

📖 **New to the project? Read [`docs/GUIDE.md`](docs/GUIDE.md)**, a full walkthrough of how everything works.
The design document is [`docs/PLAN.md`](docs/PLAN.md).

---

## Run it in IntelliJ IDEA

1. **Open** — `File → Open…` → select the `cinematch` folder → *Open as Project* (trust it if asked).
   IntelliJ sees `pom.xml` and imports it as a Maven project (bottom-right progress bar; the first import
   downloads the libraries, ~100 MB).
2. **JDK** — if IntelliJ says *"Project JDK is not defined"*: `File → Project Structure → Project → SDK →
   Download JDK…` → **version 21**, any vendor (e.g. Eclipse Temurin) → OK.
3. **Run** — pick the **CineMatch** run configuration (top-right dropdown, it comes from `.run/`) and press ▶.
   Or open `src/main/java/com/cinematch/CineMatchApplication.java` and click the green ▶ next to `main`.
4. Wait for `CineMatch is ready on http://localhost:8080` in the console, then open **http://localhost:8080**.
5. **Sign in** as `demo` / `demo1234` (a ready-made sci-fi + Pixar fan), or create your own account.

Run the unit tests with the **All tests** run configuration (or right-click `src/test/java` → *Run 'All Tests'*).

> First start: the app downloads the MovieLens dataset (~1 MB) into `./data/` if it isn't there yet,
> imports the 9,742 movies into the H2 database and trains the models. This takes a few seconds.
> Later starts reuse everything in `./data/`.

### Optional: real posters and "where to stream"

Get a free API key at [themoviedb.org](https://www.themoviedb.org/settings/api), then in IntelliJ:
`Run → Edit Configurations… → CineMatch → Environment variables` → `TMDB_API_KEY=your_key`.
Change the region with `cinematch.tmdb.region` in `application.properties` (default `IN`).
Without a key, CineMatch draws its own posters.

---

## What to try

1. Sign in as **demo** and look at the home page reasons ("Because you liked The Matrix").
2. Open a movie you'd never watch and rate it 1★. Go back home and the picks change instantly.
3. Open a movie and press **Finished it**. Watching counts as feedback even without a rating.
4. Create a new account. The onboarding answers alone produce a personalized first page (cold start).
5. Open **Model Lab** → **Run evaluation** to compare the five strategies on held-out data.
6. Call the API: `http://localhost:8080/api/movies/2571/similar` (movies similar to *The Matrix*).

---

## Project layout

```
src/main/java/com/cinematch/
├─ CineMatchApplication.java   entry point
├─ config/        SecurityConfig (who may see what), CineMatchProperties (cinematch.* settings)
├─ domain/        JPA entities: Movie, AppUser, UserRating, WatchEvent, WatchlistItem
├─ repository/    Spring Data interfaces (SQL generated automatically)
├─ data/          CSV + title parsing, MovieLens download/load, movie import, demo account, start-up pipeline
├─ recommender/   ItemCfModel, ContentModel, PopularityModel, HybridRecommender, RecommendationEngine
│  └─ eval/       OfflineEvaluator, Metrics, EvaluationReport
├─ service/       users, feedback, catalogue, home rows, TMDB client, poster generator, lab
└─ web/           MVC controllers, REST API
src/main/resources/
├─ application.properties
├─ templates/     Thymeleaf pages (fragments.html holds the shared nav, cards and rows)
└─ static/        css/app.css, js/app.js, favicon.svg
src/test/java/    JUnit 5 tests for parsing, similarity math, content scoring, metrics, hybrid weights
```

## REST API

| Method | Path | Notes |
|---|---|---|
| GET | `/api/movies?q=&genre=&sort=popular\|rating\|newest\|title&page=0` | Paged search |
| GET | `/api/movies/{id}` | One movie |
| GET | `/api/movies/{id}/similar?limit=12` | "More like this" |
| GET | `/api/me/recommendations?limit=20` | Signed-in user's picks with reasons |

## Configuration (`application.properties`)

| Property | Default | Meaning |
|---|---|---|
| `cinematch.recommender.neighbors` | 50 | Similar movies remembered per movie (item-CF K) |
| `cinematch.recommender.min-item-ratings` | 10 | Movies with fewer ratings are left out of item-CF |
| `cinematch.recommender.shrinkage` | 10 | λ in n/(n+λ), damps similarities based on few co-raters |
| `cinematch.recommender.popularity-prior-votes` | 20 | m in the Bayesian average |
| `cinematch.recommender.min-ratings-to-recommend` | 5 | Never recommend movies rated by fewer people |
| `cinematch.recommender.retrain-minutes` | 30 | Background retraining interval |
| `cinematch.demo.*` | enabled, demo / demo1234 | Demo account created on first start |

**Use PostgreSQL instead of H2:** add the `org.postgresql:postgresql` dependency and change the three
`spring.datasource.*` lines.

## Troubleshooting

| Problem | Fix |
|---|---|
| `Could not download the dataset` | Download `ml-latest-small.zip` from [grouplens.org](https://grouplens.org/datasets/movielens/latest/) in a browser and unzip it so `data/ml-latest-small/movies.csv` exists. Restart. |
| `Port 8080 was already in use` | Stop the other app, or add `server.port=8081` to `application.properties`. |
| Start fresh (new demo account, empty ratings) | Stop the app and delete `data/cinematch-db.mv.db`. |
| Red imports in IntelliJ | Right-click `pom.xml` → *Maven → Reload project*; check the project SDK is 21. |

## Credits

- Ratings data: F. Maxwell Harper and Joseph A. Konstan. 2015. *The MovieLens Datasets: History and Context.*
  ACM TiiS 5(4). The dataset may not be redistributed, which is why `data/` is git-ignored.
- Optional metadata: [TMDB](https://www.themoviedb.org/). This product uses the TMDB API but is not endorsed or certified by TMDB.
  Streaming availability data by JustWatch.
