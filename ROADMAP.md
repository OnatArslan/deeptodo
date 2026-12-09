# DeepToDo — Roadmap

Hedef: [SPEC.md](SPEC.md)'deki workspace sürümünü, React arayüzüyle birlikte ücretsiz bir sunucuda canlıya alıp v1'e
getirmek; Onat backend adımlarını aktif review ile öğrenir, frontend'i (F) Claude review'sız yazar (bitti tanımı: SPEC §10). Her adımın kuralları spec'te; hangi bölümün hangi adıma ait olduğu SPEC'in başındaki tabloda.
Claude her adımın planını anlatır, Onat onaylar, Claude yazar ve anlatır, Onat diff'ten review eder; dört çekirdek parçayı
(J4, W2, S1, S4) Onat kendisi yazar (`CLAUDE.md` → "Roller", "Çalışma biçimi"; karar 2026-11-23, S4 2026-12-03,
durum makinesi 2026-12-09'da C2'den J4'e).

**Sıra (karar 2026-11-13; 2026-11-26'da M, Q5–Q6 ve F, 2026-11-30'da R ve K eklendi; 2026-12-03'te S Keycloak'a
geçti; 2026-12-09'da Data JPA Web'in önüne alındı): Spring Core → Data JPA → Web → Security (Keycloak) → Üyelik → Redis →
Kafka → Test / paket / canlı → Frontend**, backend kısmı Onat'ın kurslarıyla aynı sırada.
Bedeli bilinçli:
- Bellekte ya da sahte implementasyon yok (karar 2026-12-09): her domain parçası ilk yazıldığı anda Flyway tablosu,
  entity'si ve Spring Data repository'siyle doğar (workspace J2'de, project J3'te, todo J4'te). Sonradan yerine başkası
  gelecek geçici kod yazılmaz.
- W1'e kadar `/actuator/health` dışında HTTP ucu yoktur. J adımları Testcontainers'la gerçek PostgreSQL'e karşı service
  testleriyle ve `psql`'le doğrulanır; REST uçları W adımlarında hazır service'lerin önüne gelir.
- S3'e kadar istekte token, S4'e kadar uygulamada kullanıcı kaydı, M1'e kadar workspace'lerin üyesi yoktur. Üyelik sonradan dolu tablolara eklenir; bu da
  gerçek projelerde sık yaşanan bir iştir ve kendi başına öğretir.
- S (kimlik doğrulama: "sen kimsin?") ile M (yetki: "bu workspace'te ne yapabilirsin?") ayrı bölümlerdir.
- Redis ve Kafka, üzerine kuracakları şey (kimlik, üyelik, domain işlemleri) bittikten sonra gelir: R2 M'nin üyelik
  kontrolünü cache'ler, K1 var olan işlemlere olay ekler. PostgreSQL container'ı J1'de, Redis, Kafka ve Keycloak
  container'ları Q1'de kurulduğu için R ve K'nin otomatik testlerinin çoğu Q1'de yazılır; R ve K adımlarında doğrulama curl, `redis-cli` ve Kafka console consumer'la.

Bir adım tek bir şey öğretir ve ~300 satırı geçmez. Adım bitince `[x]` yazılır; commit SHA'sı, adım commit edildikten
sonra bir sonraki commit'te eklenir. Sıra değişikliği Onat'ın kararıdır.

İşaretler: `[ ]` yapılmadı · `[x]` tamamlandı · 🔬 derin anlatım (auth ve yetki)

Geçmiş: 2026-11-26'da proje workspace sürümüyle sıfırdan başladı (spec v9). Önceki küçük sürüm (spec v8, kişisel todo) ve
2026-11-11'e kadarki büyük workspace sürümü (spec v5) git geçmişinde. Kendi auth implementasyonunun son hali
`inapp-auth-r8a` tag'inde; Claude'un ders olarak yazdığı Boot iskeleti `529a964`'te. Hepsi yalnız referans.
2026-12-03'te kimlik doğrulama baştan Keycloak'a alındı (spec v11); kendi auth akışımızın planı (eski S1–S7, spec v10)
git geçmişinde. 2026-12-09'da C2 (bellekte `Todo`) kaldırıldı ve Data JPA Web'in önüne alındı (spec v12); eski
C → W → J planı git geçmişinde.

---

## C — Spring Core & Boot

- [ ] **C1** Kurulum: start.spring.io (Boot 4.2, Java 21, Maven; **yalnız** webmvc, validation, actuator — DB yok);
  `@SpringBootApplication`, auto-configuration ve condition raporu, `application.yaml`, `local` profili, `/actuator/health` UP

Eski C2 (bellekte `Todo`, 2026-12-09'da kaldırıldı): `Clock` bean'i J1'e; `Todo`, durum makinesi ve
`@ConfigurationProperties` (liste sınırları) J4'e geçti.

## J — Spring Data JPA (karar 2026-12-09: Web'den önce, bellekte ara aşama yok)

- [ ] **J1** Persistence altyapısı: PostgreSQL driver, Spring Data JPA, `spring-boot-starter-flyway` +
  `flyway-database-postgresql`, local DB volume'ünün sıfırlanması, `ddl-auto: validate`, `open-in-view: false`, `Clock`
  bean'i ve auditing'in zamanı ondan alması, UUID v7 kararı, Testcontainers PostgreSQL ile test altyapısı (iş tablosu yok)
- [ ] **J2** Workspace: `workspaces` migration'ı, `Workspace` entity'si (UUID v7, enum string, auditing), repository,
  service (oluştur / getir / listele / ad değiştir / arşivle; henüz üyelik yok), Testcontainers'la service testleri
- [ ] **J3** Project: migration, `@ManyToOne` Workspace, service (CRUD + arşiv), workspace içinde harf duyarsız tekil ad,
  `(id, workspace)` tekilliği
- [ ] **J4** Todo: `todos` migration'ı (zorunlu project, `(project, workspace)` composite FK'si, CHECK'ler, `version`
  kolonu), entity (`@Version`), repository, service (oluştur / getir / sil / durum değiştir; kayıt `id + workspaceId` ile
  aranır), aktif project kontrolü (404 / 409), `@ConfigurationProperties` (liste sınırları); **durum makinesi
  (`changeStatus`) Onat'ın çekirdek parçası**, unit testiyle
- [ ] **J5** Tags + `TodoTag` join entity: tag service'i, todo'ya ekle / çıkar (idempotent), iki composite FK, silmede temizlik
- [ ] **J6** Liste: sayfalama + sıralama, filtreleme (`Specification`), N+1 ölçümü ve çözümü (fetch join /
  `@EntityGraph`), index (`EXPLAIN ANALYZE`); büyürse ikiye bölünür

## W — Spring Web

- [ ] **W1** Workspace ve project REST: hazır service'lerin önüne controller'lar, record DTO'lar, Bean Validation,
  `ResponseEntity` + `Location`; project `id + workspaceId` ile aranır (başka workspace'in kaydı 404)
- [ ] **W2** Hata sözleşmesi: `@RestControllerAdvice`, `ProblemDetail`, HTTP bilmeyen domain exception'ları (403 / 404 / 409),
  validation 400 + `errors` listesi, bozuk JSON 400, 405
- [ ] **W3** Todo ve tag REST, workspace altında: oluştur / getir / sil / durum geçişi (geçersizi 409), liste ilk günden
  sayfalı, sıralı ve filtreli (kendi `Page` DTO'su), tag CRUD ve todo'ya takma / çıkarma
- [ ] **W4** `PATCH`: JSON Merge Patch anlamı ("alan yok" ile `null` farkı), `version` zorunlu, çakışma 409

## S — Kimlik: Keycloak + Spring Security (karar 2026-12-03: baştan Keycloak) 🔬

- [ ] **S1** `SecurityFilterChain`: stateless, CSRF kararı, health açık, gerisi kilitli; 401 `ProblemDetail`
  (henüz token doğrulama yok: her korumalı istek 401)
- [ ] **S2** Local Keycloak: compose'a `keycloak` (sürümü sabit, `start-dev`, DB'si aynı PostgreSQL'de ayrı database),
  admin parolası `secrets/`'tan, `deeptodo` realm'i JSON olarak repoda ve açılışta import (`deeptodo-web` PKCE,
  `deeptodo-dev-cli`, `deeptodo-api` audience scope'u); curl ile token alıp local'de çözmek, discovery ve JWKS (SPEC §3)
- [ ] **S3** Resource server: `issuer-uri`, `aud` doğrulaması, `kid` ve JWKS cache'i, saat farkı payı; hata modları
  (süresi dolmuş, yanlış `aud`, başka realm, ID token, bozuk imza, Keycloak kapalıyken); 401'in `WWW-Authenticate`'i
- [ ] **S4** Kullanıcı: `users` migration'ı + `User` entity (`keycloakId`), ilk istekte kullanıcı açma (eşzamanlı ilk
  isteklerde tek kayıt), profil eşitleme, `CurrentUser`, `GET /api/users/me`, kapalı hesaba 401
- [ ] **S5** Oturumun yaşam döngüsü Keycloak'ta (az kod, çok deneme): authorization code + PKCE akışı adım adım, refresh
  rotation ve tekrar kullanılan refresh token, logout (end-session), brute-force koruması, token ve oturum süreleri; her
  birinin realm ayarı ve kendi yazsaydık nasıl olurdu karşılaştırması
- [ ] **S6** Hesap kapatma: `DELETE /api/users/me`, commit'ten sonra Keycloak Admin API (`deeptodo-api-admin`, client
  credentials, Spring Security OAuth2 Client + `RestClient`), çağrı başarısız olunca ne olur

## M — Üyelik ve yetki 🔬

- [ ] **M1** Üyelik: `workspace_members` migration'ı ve todo'ya oluşturan kolonu (dolu tablolara), workspace oluşturanın
  aynı transaction'da OWNER olması, `requireMember`, bütün workspace sorgularının üyeliğe göre çalışması (üye değilse 404),
  "benim workspace'lerim", `myRole`
- [ ] **M2** Üye yönetimi ve roller: üye ekle (email ile) / çıkar / rol değiştir / ayrıl, `requireOwner` (403), son OWNER
  kuralı ve workspace satır kilidi (eşzamanlı rol düşürme), arşivli workspace'in salt okunurluğu, hesap kapatmanın üyeliklere
  etkisi (U10, U11)
- [ ] **M3** Atama: `todo_assignees` migration'ı, üyeliğe composite FK, ata / kaldır (idempotent), `assigneeId` filtresi,
  üye çıkarılınca atamaların temizliği, liste cevabında atananlar (N+1 yeniden ölçülür)

## R — Redis (karar 2026-11-30: v1'in parçası)

- [ ] **R1** Redis altyapısı + API rate limit: compose'a `redis`, Spring Data Redis, kullanıcı başına yazma sayacı
  (atomik `INCR` + `EXPIRE`), kimlik doğrulamadan sonra çalışan filter / interceptor, 429 `ProblemDetail` +
  `Retry-After`, Redis yokken fail-open (SPEC §13 RL1–RL6; login'i Keycloak sınırlar)
- [ ] **R2** Üyelik cache'i: `requireMember` / `requireOwner` için cache-aside, commit sonrası invalidation (ekleme, rol
  değişikliği, çıkarma, ayrılma, hesap kapatma), bayat yetki yarışının denenerek gösterilmesi, Redis yokken DB'ye düşme,
  `@CacheEvict` mi açık `RedisTemplate` mi kararı; sorgu sayısı yeniden ölçülür (SPEC §13 MC1–MC5)

## K — Kafka (karar 2026-11-30: v1'in parçası)

- [ ] **K1** Transactional outbox: compose'a `kafka` (KRaft, tek broker), `outbox_events` migration'ı, olay zarfı, ilk
  olayların domain işlemiyle aynı transaction'da yazılması, relay (`@Scheduled`, `FOR UPDATE SKIP LOCKED`), idempotent
  producer, key = workspace, yayınlanmış satırların temizliği (SPEC §14 OB1–OB5)
- [ ] **K2** Consumer + aktivite akışı: `activities` ve `processed_events` migration'ları, olay listesinin tamamlanması,
  idempotent consumer, retry + DLT, `GET /api/workspaces/{wid}/activity` (sayfalı, üyelik kontrollü), eventual
  consistency (SPEC §14 CE1–CE5)

## Q — Test, paket ve canlı

- [ ] **Q1** Testcontainers'ın kalanı (Redis, Kafka, Keycloak; PostgreSQL J1'de) + SPEC §10'daki entegrasyon testleri (gerçek
  Keycloak token'ıyla doğrulama, ilk istekte kullanıcı yarışı, hesap kapatma, workspace sınırı ve roller `jwt()` ile,
  son OWNER yarışı, constraint'ler, optimistic locking, rate limit, üyelik cache'i, outbox ve consumer; Kafka sonuçları
  Awaitility ile)
- [ ] **Q2** OpenAPI (springdoc) + Keycloak'a bağlı OAuth2 security scheme (Swagger UI'da PKCE ile giriş)
- [ ] **Q3** Dockerfile (multi-stage, non-root) + compose'a app servisi (PostgreSQL, Redis, Kafka, Keycloak ile birlikte) + README
  (çalıştırma, tasarım kararları)
- [ ] **Q4** CI (GitHub Actions): her push'ta `./mvnw verify` (Testcontainers), `linux/arm64` image build, GHCR'a push
  (commit SHA etiketiyle); kırmızı build push etmez (SPEC §11 D1, D3, D4)
- [ ] **Q5** Sunucu: Oracle Cloud Always Free ARM VM (hesabı Onat açar), SSH yalnız anahtarla, Oracle ağ kuralları + sunucu
  firewall'u (22 / 80 / 443), Docker + compose (app, PostgreSQL, Redis, Kafka, Keycloak, Caddy; Kafka ve Keycloak
  heap'leri sınırlı, toplam bellek ölçülür), domain + otomatik HTTPS, Keycloak production modunda `/auth` altında
  (yönetim konsolu dışarı kapalı, production realm'i), production config ve secret'lar sunucuda (Onat girer), iki
  database'in günlük `pg_dump` yedeği ve bir kez geri yükleme (D7–D12)
- [ ] **Q6** CD (GitHub Actions): `main`'e push'ta SSH ile deploy (yeni SHA → `compose pull` + `up -d`), health duman testi,
  başarısızsa önceki SHA'ya dönüş → backend canlıda (karar 2026-11-24 public deploy, 2026-11-26 Actions + ücretsiz sunucu)

## F — Frontend (React; Claude yazar, Onat review etmez; karar 2026-11-26)

- [ ] **F1** İskelet: `frontend/` (Vite + React + TypeScript), router, OpenAPI'den üretilen API tipleri, OIDC akışı
  (Keycloak'a yönlendirme, PKCE, bellekte token'lar, tek refresh, sessiz yeniden giriş, çıkış), Vite proxy (SPEC §12)
- [ ] **F2** Workspace ekranları: workspace listesi / oluşturma / arşiv, üyeler (ekle, rol, çıkar, ayrıl), project ve tag
  yönetimi, aktivite akışı
- [ ] **F3** Todo ekranları: liste (filtre, sayfalama, sıralama), oluştur / düzenle (`version`, 409 mesajı), durum geçişi,
  tag takma, atama, silme; hesap ekranı
- [ ] **F4** Frontend canlıda: frontend build'i CI'a girer, statik dosyalar Caddy'den aynı domain'de servis edilir
  (`/` frontend, `/api` backend), canlıda uçtan uca deneme → **v1** (SPEC §10 bitti tanımı)

## O — Opsiyonel (v1'den sonra)

_Şimdilik boş._ Eski O1 (Keycloak'a geçiş) 2026-12-03'te S bölümünün kendisi oldu; Redis ve Kafka (eski O2 ve O3)
2026-11-30'da v1'e alındı (R ve K bölümleri).

---

## Kurs eşleştirmesi (karar 2026-11-15)

Tutor'lar (claude.ai) projeyle paralel gider. Spring kursları **tam zamanında** okunur: bir adıma başlamadan hemen önce o
adımın satırındaki başlıklar okunur, sonra adım yazılır. Adım planı bu başlıkları "Önce oku" olarak verir ve kursun derin
anlattığını tekrar etmez; plan ve anlatım, kavramın bu projede nasıl uygulandığına odaklanır.

Bir adımın akışı:

```text
"sıradaki" → adım planı ("Önce oku" satırıyla) → Onat tutor'da başlıkları okur, planı onaylar
→ Claude önceki adımı commit eder, yeni adımı yazar (commit etmeden) → Onat diff'ten review eder, kontrol sorularını cevaplar
→ ROADMAP [x] + STATUS → "sıradaki"
```

Kurs dosyaları chat sırasıyla ilerleyecek şekilde kurulu (örneğin Core'da 1. chat 1–5, 2. chat 6–9). Adımlar ise farklı
chat'lerden başlık ister. Bu yüzden başlık **doğrudan istenir**: spring-tutor'da yeni bir chat'te "Spring Core kursu,
4. başlık". Onat kursları sırayla ("devam") da okuyabilir.

Kısaltmalar: **Core** = Spring Core, **Web** = Spring Web, **JPA1** = JPA 1 (mapping), **JPA2** = JPA 2 (sorgu),
**Sec** = Spring Security (Keycloak'a göre baştan yazıldı, karar 2026-12-03; 12 başlık: 1–3 Spring Security mimarisi,
4–6 OAuth2 / OIDC, Keycloak ve JWT, 7–10 resource server, kullanıcı, oturum ve servisten servise çağrı, 11 authorization,
12 test), **SQL:** sql-tutor'a sorulacak konu (kurs dosyası yok, numara yok). Numaralar kurs
dosyalarındaki başlık numaraları. Bir başlık birden fazla adıma yarıyorsa yalnız ilk adımda okunur; sonraki adımda
"tekrar" diye geçer. M adımlarının satırları ilk kez yazıldı (2026-11-26); kesin başlık o adımın planında doğrulanır.
J ve W satırları 2026-12-09'da yeni sıraya taşındı; J1 ile J2 arasındaki bölüşüm başlık adlarına bakılmadan yapıldı,
J1'in planında kurs dosyasıyla doğrulanır.

| Adım | Önce oku | Java kursunda bağı |
|---|---|---|
| C1 | Core 1, 4, 5, 6, 9 | 5 (SOLID, DI ve IoC) |
| J1 | Core 2, 3, 7 · JPA1 7 · SQL: tipler, key'ler ve constraint'ler | |
| J2 | JPA1 1, 2, 6 · JPA2 1, 7 | 9 (Proxy) |
| J3 | JPA1 3, 4 · JPA2 2 · SQL: ilişkiler ve normalization | |
| J4 | SQL: composite FK ile aynı workspace'e ait olmayı DB'de korumak · tekrar: JPA1 4 ve JPA1 7'nin `@Version` kısmı | 8 (State), 3 (sealed / pattern matching) |
| J5 | JPA1 5 | |
| J6 | JPA2 3, 4, 5, 6, 8 · SQL: index ve EXPLAIN | |
| W1 | Web 1, 2, 3, 5 | |
| W2 | Web 4 | |
| W3 | tekrar: Web 5 (Pageable) | |
| W4 | tekrar: Web 2'nin Jackson / Merge Patch kısmı · SQL: transaction, isolation ve locking | |
| S1 | Sec 1, 2, 3 · Web 6 | 12 (Chain of Responsibility) |
| S2 | Sec 4, 5 | |
| S3 | Sec 6, 7 | |
| S4 | Sec 8 (tekrar: Sec 2) · SQL: koşullu ekleme (`INSERT … ON CONFLICT`) | |
| S5 | Sec 9 | |
| S6 | Sec 10 · Web 7 (HTTP client'lar) | |
| M1 | Sec 11 · SQL: dolu tabloya zorunlu kolon eklemek (backfill) | |
| M2 | SQL: satır kilidi (`SELECT … FOR UPDATE`) ve "satır kümesi" kuralları · JPA'da pessimistic lock (başlık M2'nin planında) | 13 (aggregate sınırı ve tutarlılık) |
| M3 | tekrar: JPA1 5 · tekrar: J4'ün composite FK konusu | |
| R1 | redis-tutor: Redis temelleri, key'ler ve TTL, atomiklik (`INCR`, Lua / `MULTI`), Spring Data Redis (numaralar R1'in planında) | |
| R2 | redis-tutor: cache-aside ve invalidation, Spring Cache (numaralar R2'nin planında) · Core 8'in event kısmı (`@TransactionalEventListener`) | |
| K1 | kafka-tutor: topic, partition ve key, producer (acks, idempotence), outbox (numaralar K1'in planında) · Core 8'in scheduling kısmı | 11 (Observer ve event'ler) |
| K2 | kafka-tutor: consumer group, offset, retry ve DLT, idempotent consumer (numaralar K2'nin planında) | |
| Q1 | Sec 12 | |
| Q2 | Web 8 | |
| Q4 | devops-tutor: CI/CD kursu · docker-tutor: image, multi-arch build ve registry (başlık numaraları Q4'ün planında verilir) | |
| Q5 | networking-tutor: DNS, TLS / HTTPS, reverse proxy, firewall · docker-tutor: compose, volume, restart policy (numaralar Q5'in planında) | |
| Q6 | devops-tutor: CI/CD kursunun deploy ve rollback kısmı (numara Q6'nın planında) | |
| F1–F4 | — (frontend öğrenme hedefi değil) | |

"Java kursunda bağı" sütunu java-tutor'daki 14 başlıklık "Java OOP ve design patterns" kursunun numaralarıdır (2026-11-28);
bu başlıklar ilgili adımdan önce okunursa yeter, kurs paralel gider.

Web 7 (HTTP client'lar) 2026-12-03'te S6'da karşılık buldu (Keycloak Admin API). Core 8
(event'ler, async, scheduling) R2 ve K1'de karşılık buldu (2026-11-30). Java ve SQL (tutor modunda) kendi hızında gider; tablo yalnız doğrudan bağları gösterir.
