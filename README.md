# IVR Backend — Spring Boot + Kotlin

Backend для мобильной образовательной игры по финансовой грамотности.  
Обеспечивает авторизацию игроков, хранение прогресса и классификацию интересов через ML модель.

---

## Стек

| Что | Чем |
|-----|-----|
| Язык | Kotlin |
| Фреймворк | Spring Boot 4.1.0 |
| База данных | PostgreSQL (Supabase) |
| Авторизация | JWT (JJWT 0.12.6) |
| ML сервис | Python FastAPI (отдельный микросервис) |
| Хостинг | Railway.app |

---

## Архитектура

```
Unity (WebGL / Mobile)
        │
        │ HTTPS + "Authorization: Bearer <token>"
        ▼
┌───────────────────────────────────────┐
│         Spring Boot (этот проект)     │
│                                       │
│  JwtFilter                            │  ← проверяет токен в КАЖДОМ запросе
│  SecurityConfig                       │  ← /auth/** открыт, остальное — токен
│  AuthController   /auth/register      │  ← регистрация
│                   /auth/login         │  ← вход
│  PlayerController /player/profile     │  ← профиль игрока
│                   /player/interests   │  ← установить интересы через ML
│                   /player/progress    │  ← обновить прогресс в игре
└────────────┬────────────┬─────────────┘
             │            │
             ▼            ▼
     PostgreSQL       FastAPI (Python)
     (Supabase)       ML модель .pkl
                      классификатор интересов
```

---

## Структура проекта

```
src/main/kotlin/com/example/demo/
│
├── DemoApplication.kt          # точка входа, запускает Spring
│
├── config/
│   └── AppConfig.kt            # общие бины: RestTemplate, BCrypt, CORS
│
├── auth/                       # всё что связано с авторизацией
│   ├── AuthController.kt       # эндпоинты /auth/register и /auth/login
│   ├── AuthDtos.kt             # RegisterRequest, LoginRequest, AuthResponse
│   ├── JwtService.kt           # генерация и проверка JWT токенов
│   ├── JwtFilter.kt            # фильтр — перехватывает каждый запрос
│   └── SecurityConfig.kt       # настройки Spring Security
│
├── player/                     # всё что связано с игроком
│   ├── Player.kt               # JPA entity → таблица players
│   ├── PlayerProgress.kt       # JPA entity → таблица player_progress
│   ├── PlayerRepository.kt     # интерфейсы для запросов к БД
│   ├── PlayerDtos.kt           # DTO: запросы и ответы
│   ├── PlayerService.kt        # бизнес-логика
│   └── PlayerController.kt     # эндпоинты /player/*
│
└── ml/
    ├── MlClient.kt             # HTTP клиент к Python FastAPI
    └── MlDtos.kt               # DTO для общения с ML сервисом
```

---

## База данных

### Таблица `players`

Создаётся автоматически Hibernate при первом запуске (`ddl-auto=update`).

| Колонка | Тип | Описание |
|---------|-----|----------|
| `id` | VARCHAR (UUID) | первичный ключ, генерируется автоматически |
| `email` | VARCHAR UNIQUE | email игрока, уникальный |
| `password_hash` | VARCHAR | пароль зашифрованный через BCrypt |
| `nickname` | VARCHAR | никнейм, по умолчанию — часть email до @ |
| `interests` | VARCHAR | интересы через запятую: `"игры,учёба"` |
| `created_at` | TIMESTAMP | время регистрации |

### Таблица `player_progress`

| Колонка | Тип | Описание |
|---------|-----|----------|
| `player_id` | VARCHAR | первичный ключ + **FK → players.id** |
| `fin_literacy_score` | INT | очки финансовой грамотности |
| `level` | INT | текущий уровень в игре |
| `last_updated` | TIMESTAMP | время последнего обновления |

`player_id` — это одновременно и первичный ключ таблицы, и внешний ключ на `players.id`.  
Это значит: у каждого игрока ровно одна запись прогресса, и прогресс без игрока существовать не может.

---

## Как работает авторизация

### Регистрация (`POST /auth/register`)

```
Unity отправляет:
{
  "email": "user@example.com",
  "password": "mypassword",
  "nickname": "Player1"        ← необязательно
}

Spring делает:
1. Проверяет что email не занят
2. Шифрует пароль через BCrypt
3. Сохраняет игрока в БД
4. Генерирует JWT токен с playerId внутри

Spring возвращает:
{
  "token": "eyJhbGci...",
  "playerId": "uuid-игрока"
}
```

### Вход (`POST /auth/login`)

```
Unity отправляет:
{
  "email": "user@example.com",
  "password": "mypassword"
}

Spring делает:
1. Ищет игрока по email
2. Сравнивает пароль с BCrypt хэшем
3. Генерирует новый JWT токен

Spring возвращает:
{
  "token": "eyJhbGci...",
  "playerId": "uuid-игрока"
}
```

### Как работает JWT токен

JWT — это строка из трёх частей разделённых точкой:

```
eyJhbGciOiJIUzI1NiJ9        ← алгоритм (заголовок, base64)
.eyJzdWIiOiJ1dWlkLWlncm9rYSJ9  ← данные: playerId, срок (payload, base64)
.HMAC_SHA256_подпись         ← подпись, гарантирует подлинность
```

Токен **не хранится на сервере**. При каждом запросе Spring:
1. Берёт токен из заголовка `Authorization: Bearer <token>`
2. Проверяет подпись (если кто-то подделал токен — подпись не совпадёт)
3. Проверяет срок действия (7 дней)
4. Извлекает `playerId` и кладёт в контекст запроса

### Защищённые маршруты

Все маршруты кроме `/auth/**` требуют токен.  
Если токена нет или он недействителен → `401 Unauthorized`.

---

## API эндпоинты

### Авторизация (без токена)

| Метод | URL | Тело запроса | Ответ |
|-------|-----|-------------|-------|
| POST | `/auth/register` | `{email, password, nickname?}` | `{token, playerId}` |
| POST | `/auth/login` | `{email, password}` | `{token, playerId}` |

### Игрок (нужен токен в заголовке)

| Метод | URL | Тело запроса | Ответ |
|-------|-----|-------------|-------|
| GET | `/player/profile` | — | профиль + прогресс + интересы |
| POST | `/player/interests` | `{text: "люблю дота и экономику"}` | сохраняет интересы из ML |
| PUT | `/player/progress` | `{finLiteracyScore?, level?}` | обновляет прогресс |

Заголовок для защищённых запросов:
```
Authorization: Bearer eyJhbGci...
```

### Пример ответа `GET /player/profile`

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "email": "user@example.com",
  "nickname": "Player1",
  "level": 3,
  "finLiteracyScore": 750,
  "interests": ["игры", "учёба"]
}
```

---

## Как работает ML интеграция

1. Unity вызывает `POST /player/interests` с текстом от пользователя
2. `PlayerController` → `PlayerService.setInterests()`
3. `PlayerService` вызывает `MlClient.classifyInterests(text)`
4. `MlClient` делает HTTP POST на Python FastAPI: `http://ml-service/classify`
5. FastAPI загружает `interest_classifier.pkl` и возвращает список категорий
6. `PlayerService` сохраняет интересы в таблицу `players`

Если ML сервис недоступен — `MlClient` не падает, а возвращает `["другое"]` (fallback).

### Контракт с ML сервисом

```
Запрос:  POST /classify
         {"text": "люблю дота и экономику"}

Ответ:   {"interests": ["игры", "учёба"]}
```

Этот контракт фиксирован. Можешь полностью заменить модель — Spring не узнает об этом, если ответ остаётся в том же формате.

---

## Настройка и запуск

### 1. Supabase (база данных)

1. Зайди на [supabase.com](https://supabase.com) → создай проект
2. Перейди в `Settings → Database → Connection string`
3. Скопируй URI в формате `jdbc:postgresql://...`

### 2. `application.properties`

```properties
spring.datasource.url=jdbc:postgresql://YOUR_HOST:5432/postgres
spring.datasource.username=postgres
spring.datasource.password=YOUR_PASSWORD
spring.jpa.hibernate.ddl-auto=update

jwt.secret=замени-на-случайную-строку-минимум-32-символа
ml.service.url=http://localhost:8000
```

> **Важно:** никогда не коммить `application.properties` с реальными паролями в публичный репозиторий.

### 3. Запуск

```bash
./gradlew bootRun
```

Таблицы в БД создадутся автоматически при первом запуске.

### 4. Проверка

```bash
# Регистрация
curl -X POST http://localhost:8080/auth/register \
  -H "Content-Type: application/json" \
  -d '{"email":"test@test.com","password":"12345678"}'

# Вход
curl -X POST http://localhost:8080/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"test@test.com","password":"12345678"}'

# Профиль (вставь токен из предыдущего ответа)
curl http://localhost:8080/player/profile \
  -H "Authorization: Bearer ТОКЕН_ЗДЕСЬ"
```

---

## Деплой на Railway

1. Зайди на [railway.app](https://railway.app) → New Project → Deploy from GitHub
2. Выбери этот репозиторий
3. В переменных окружения Railway задай:
   ```
   SPRING_DATASOURCE_URL=jdbc:postgresql://...
   SPRING_DATASOURCE_PASSWORD=...
   JWT_SECRET=...
   ML_SERVICE_URL=https://твой-ml-сервис.railway.app
   ```
4. Railway сам запустит `./gradlew bootRun`

---

## Подключение из Unity (C#)

```csharp
// Регистрация
IEnumerator Register(string email, string password) {
    var body = JsonUtility.ToJson(new { email, password });
    var req = new UnityWebRequest("https://твой-апи/auth/register", "POST");
    req.uploadHandler = new UploadHandlerRaw(Encoding.UTF8.GetBytes(body));
    req.downloadHandler = new DownloadHandlerBuffer();
    req.SetRequestHeader("Content-Type", "application/json");
    yield return req.SendWebRequest();
    // сохрани token из ответа
}

// Запрос с токеном
IEnumerator GetProfile(string token) {
    var req = UnityWebRequest.Get("https://твой-апи/player/profile");
    req.SetRequestHeader("Authorization", "Bearer " + token);
    yield return req.SendWebRequest();
}
```

---

## Добавление нового функционала

### Новый эндпоинт

1. Добавь метод в `PlayerController.kt`
2. Добавь бизнес-логику в `PlayerService.kt`
3. Если нужны новые данные — добавь поле в `Player.kt` или `PlayerProgress.kt`

### Новая таблица

1. Создай новый `@Entity` класс в пакете `player/`
2. Создай `interface XxxRepository : JpaRepository<Xxx, String>`
3. Hibernate создаст таблицу автоматически

### Замена ML модели

Меняй только `ml/` пакет. Контракт (`{"text": "..."}` → `{"interests": [...]}`) должен остаться прежним.
