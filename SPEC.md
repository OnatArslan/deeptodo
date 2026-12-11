# DeepToDo — Spec

> v9 (2026-11-26): workspace sürümü. Workspace → Project → Todo; workspace'e birden çok kullanıcı üye olur (OWNER /
> MEMBER), todo'lara tag takılır ve üyeler atanır. SQL içermez; domain'i, her alanın sağlaması gereken kuralları ve
> nedenlerini anlatır. v8 (kişisel todo, workspace yok) git geçmişinde.
> v10 (2026-11-30): Redis (login rate limit, üyelik cache'i; §13) ve Kafka (transactional outbox, aktivite akışı; §14)
> opsiyonel olmaktan çıkıp v1'e girdi.
> v11 (2026-12-03): kimlik doğrulama baştan Keycloak'ta (OIDC). Uygulama yalnız resource server'dır; register, login,
> refresh ve logout Keycloak'ın işidir. Kullanıcının uygulamadaki kopyası ilk istekte oluşur (§2, §3). Kendi auth
> akışımızın (Argon2, kendi JWT'miz, refresh token rotation) spec'i v10'da, git geçmişinde.
> v12 (2026-12-09): yapım sırası Core → Data JPA → Web. Bellekte ya da sahte ara aşama yok; her entity ilk günden
> tablosu ve Spring Data repository'siyle doğar, REST uçları W adımlarında hazır service'lerin önüne gelir.
> Ana kopya repoda (`SPEC.md`), aynısı Obsidian'da (`notes/projects/deeptodo/spec.md`).

## Bu spec nasıl okunur

| § | Bölüm | Kullanan adımlar |
|---|---|---|
| 1 | Genel bakış: ürün, sözlük, entity haritası, üyelik ve yetki, ortak kurallar, kural katmanları | hepsi |
| 2 | Kullanıcı (Keycloak'taki hesabın uygulamadaki kopyası) | S4, S6, M2 |
| 3 | Kimlik doğrulama: Keycloak, token'lar, resource server | S1–S6 |
| 4 | Workspace ve üyelik (WorkspaceMember) | J2, W1, M1, M2 |
| 5 | Project | J3, W1, M1 |
| 6 | Todo: durum makinesi, PATCH, listeleme | J4, J6, W3, W4, M1 |
| 7 | Tag ve etiketleme (TodoTag) | J5, J6, W3 |
| 8 | Atama (TodoAssignee) | M3 |
| 9 | API ve hata sözleşmesi | W1–W4 ve her adımın uçları |
| 10 | Kalite: test, loglama, performans, konfigürasyon, bitti tanımı | J1, Q1–Q3 ve her adım |
| 11 | Canlı ortam: CI, ücretsiz sunucu, GitHub Actions ile deploy | Q4–Q6, F4 |
| 12 | Frontend (React; Claude yazar, review yok) | F1–F4 |
| 13 | Redis: API rate limit, üyelik cache'i | R1, R2 |
| 14 | Kafka: domain olayları, transactional outbox, aktivite akışı | K1, K2 |

Her entity bölümü aynı sırayı izler:

1. **Nedir**
2. **Yaşam döngüsü**
3. **Kurallar:** numaralı ve test edilebilir.
4. **Alanlar**
5. **Kural nerede korunur**
6. **İlişkiler**
7. **Kararlar:** neden böyle, seçilmeyen alternatif.

Bir adıma başlarken önce o adımın bölümünü oku. Her adım bu bölümdeki kuralları koda dökme işidir; adımın planı kod
yazılmadan önce anlatılır ve onaylanır (`CLAUDE.md` → "Çalışma biçimi").

---

## 1. Genel bakış

**Yapım sırası** (ROADMAP): Spring Core → Data JPA → Web → Security → Üyelik → Redis → Kafka. Spec projenin **son
halini** anlatır; yol
üstünde bazı kurallar henüz geçerli değildir:
- Bellekte ya da sahte ara aşama yoktur: workspace J2'de, project J3'te, todo J4'te doğrudan tablosu, entity'si ve
  Spring Data repository'siyle doğar. `createdAt` / `updatedAt` ve todo'nun `version`'ı ilk günden vardır.
- W1'e kadar `/actuator/health` dışında HTTP ucu yoktur; J adımlarının kuralları service testleriyle doğrulanır.
- S1'e kadar bütün uçlar açıktır. S3'ten itibaren istek Keycloak token'ıyla gelir; S4'e kadar uygulamada kullanıcı
  tablosu yoktur.
- M1'e kadar üyelik yoktur: giriş yapmış herkes her workspace'i görür. Üyelik ve "üye değilsen 404" M1'de, roller ve üye
  yönetimi M2'de, atama M3'te gelir.
- Login denemelerini Keycloak sınırlar (brute-force koruması, S5). R1'e kadar API'de istek sınırı yoktur. R2'ye kadar üyelik her istekte DB'den okunur; R2'den itibaren Redis
  cache'inden (§13).
- K1'e kadar domain olayı yayınlanmaz; aktivite akışı K2'de gelir (§14).

### Ürün

DeepToDo, ekiplerin işlerini workspace'ler içinde takip ettiği bir görev yönetimi REST API'sidir. İstemcisi React ile
yazılmış bir web arayüzüdür (§12); API curl, Postman ya da OpenAPI arayüzüyle de kullanılabilir. Uygulama ücretsiz bir
sunucuda, public HTTPS adresinde çalışır (§11).

Bir ekibin bir günü:

1. Ayşe arayüzde "Giriş"e basar, **Keycloak**'ın sayfasında kaydolur ve giriş yapar. Arayüz Keycloak'tan bir **access
   token** (5 dk) ve bir **refresh token** alır. API'ye ilk isteğinde uygulama onun kullanıcı kaydını kendiliğinden açar.
2. "Tez Ekibi" adında bir **workspace** açar; workspace'in ilk **OWNER**'ı olur.
3. Sistemde kayıtlı Mehmet'i email'iyle workspace'e **MEMBER** olarak ekler.
4. Workspace'te "Literatür" adında bir **project** açar, altına üç **todo** ekler; birine bitiş tarihi koyar.
5. "acil" adında kırmızı bir **tag** oluşturur ve iki todo'ya takar. Birini Mehmet'e **atar**.
6. Mehmet giriş yapar, "bana atanmış + acil + tamamlanmamış" filtresiyle listesini görür. Todo'yu `IN_PROGRESS`, sonra
   `DONE` yapar; tamamlanma zamanı kendiliğinden yazılır.
7. Mehmet project'i arşivlemeye çalışır: 403, bu OWNER'ın işi. Ayşe arşivler; todo'lar durur ama project'e yeni todo
   eklenemez.
8. Ayşe, Mehmet'i de OWNER yapar. Artık workspace'ten ayrılabilir; Mehmet son OWNER olarak kalır.

Zeynep de aynı sistemde ama "Tez Ekibi"nin üyesi değil. Workspace'in hiçbir kaydını göremez, değiştiremez; var olup
olmadığını bile öğrenemez.

### Sözlük

| Terim | Anlamı |
|---|---|
| **Kullanıcı (User)** | Keycloak'ta hesabı olan ve API'ye en az bir kez istek yapmış kişi; uygulamadaki kaydı Keycloak hesabının kopyasıdır |
| **Keycloak** | Kimlik sağlayıcı (identity provider, authorization server). Kayıt, giriş, parola, oturum ve token üretimi onun işidir |
| **Realm** | Keycloak'ta kullanıcıların, client'ların ve ayarların ayrı tutulduğu alan. Bu projede tek realm: `deeptodo` |
| **Client** | Keycloak'tan token isteyen uygulama: React arayüzü (`deeptodo-web`), local'de curl için `deeptodo-dev-cli`, API'nin yönetim çağrıları için `deeptodo-api-admin` |
| **Workspace** | Bir ekibin çalışma alanı. Project, todo ve tag'ler bir workspace'e aittir; yetkinin sınırıdır |
| **Üyelik (WorkspaceMember)** | "Şu kullanıcı şu workspace'in şu rolde üyesi" kaydı |
| **OWNER / MEMBER** | Workspace içindeki iki rol. OWNER workspace'i ve üyeleri yönetir; MEMBER içerikle çalışır |
| **Project** | Workspace içinde todo'ları gruplayan klasör. Her todo tam olarak bir project'tedir |
| **Todo** | Yapılacak bir iş: başlık, durum, öncelik, isteğe bağlı bitiş tarihi |
| **Tag** | Workspace düzeyinde, todo'lara takılan serbest etiket |
| **Etiketleme (TodoTag)** | "Şu tag şu todo'ya takılı" kaydı |
| **Atama (TodoAssignee)** | "Şu todo şu üyeye atanmış" kaydı. Bir todo'nun birden çok atananı olabilir |
| **Access token** | Keycloak'ın imzaladığı kısa ömürlü kimlik kartı (JWT). Her API isteğinde `Authorization` header'ında gider |
| **Refresh token** | Keycloak'tan yeni access token almak için kullanılan, tek kullanımlık (rotation) değer. API'ye hiç gitmez |
| **Oturum (SSO session)** | Keycloak'ta bir girişle başlayan oturum. Refresh token'lar ona bağlıdır; oturum kapanınca hepsi geçersizdir |
| **Arşivleme** | Kaydı silmeden "kullanım dışı", salt okunur yapmak |
| **Kapatma (deactivate)** | Kullanıcı hesabını silmeden kullanılamaz yapmak |

### Entity haritası

```text
   ┌──────────────┐  1:N  ┌──────────────────┐  N:1  ┌─────────────┐
   │     User     │──────▶│ WorkspaceMember  │◀──────│  Workspace  │
   └──────▲───────┘       └────────▲─────────┘       └──┬───────┬──┘
          ┆ sub (kopya)            │ (workspace, user)  │ 1:N   │ 1:N
   ┌──────┴───────┐                │                ┌───▼────┐ ┌▼──────┐
   │   Keycloak   │                │                │Project │ │  Tag  │
   │   hesabı     │                │                └───┬────┘ └───▲───┘
   └──────────────┘                │                    │          │
                                   │                    │ 1:N      │
                         ┌─────────┴──────┐        ┌────▼────┐     │
                         │  TodoAssignee  │───────▶│  Todo   │◀────┤
                         └────────────────┘  N:1   └─────────┘     │
                                                   1:N ▲      ┌────┴────┐
                                                       └──────│ TodoTag │
                                                              └─────────┘
```

- Keycloak hesabı bu uygulamanın tablolarında değil, Keycloak'ın kendi veritabanındadır. `User` ona yalnız token'daki
  `sub` ile bağlanır; FK yoktur (§2).
- Project ve Tag bir workspace'e aittir. Todo bir project'e aittir, dolayısıyla o project'in workspace'ine.
- Todo, workspace'ini ayrıca kendisi de taşır (`workspaceId`). Neden: §6 "Kararlar".
- Todo ile Tag arasındaki çoka-çok ilişki **TodoTag**, Todo ile üye arasındaki çoka-çok ilişki **TodoAssignee** üzerinden
  kurulur. İkisi de kendi kaydı olan açık entity'lerdir.
- **Farklı workspace'lerin kayıtları birbirine asla bağlanamaz:** A workspace'inin todo'su B'nin project'ine giremez, B'nin
  tag'i takılamaz, A'nın üyesi olmayan biri A'nın todo'suna atanamaz. Bu kural hem kodda hem DB'de korunur (§5–§8).

### Temel ilke: workspace sınırı ve üyelik

Yetki iki soruya iner:

1. **İsteği yapan kullanıcı bu workspace'in üyesi mi?** Değilse workspace'in içindeki her şey yoktur: **404**.
2. **Üyeyse, rolü bu işlem için yeterli mi?** Değilse **403**.

- Workspace'in içindeki her kayıt "bu id" **ve** "bu workspace" ile aranır (`id + workspaceId`). Önce id ile bulup sonra
  workspace'i kontrol etmek ikinci tercihtir: unutulmaya açıktır, ayrıca iki ayrı hata yolu üretir.
- Üye olmayana **404**, 403 değil. 403, "workspace var ama sen üye değilsin" demektir; varlığını sızdırır.
- Üyeye **403**. Üye workspace'i zaten görüyor; saklanacak bir şey yok, "yetkin yetmiyor" demek dürüst cevaptır.
- Üyelik ve rol token'a yazılmaz. Token yalnız "sen kimsin"i söyler; "hangi workspace'te hangi roldesin" her istekte
  sunucu tarafında okunur: R2'ye kadar DB'den, R2'den itibaren Redis cache'inden. Üyeliği değiştiren her işlem cache'i
  temizler (§13 MC3), bu yüzden rol değişikliği ya da üyelikten çıkarılma yine anında geçerli olur, token'ın süresinin
  dolmasını beklemez.

#### Yetki tablosu (M2'den itibaren)

| İşlem | MEMBER | OWNER |
|---|:-:|:-:|
| Workspace'i, üyelerini, project / todo / tag'lerini görmek | ✓ | ✓ |
| Workspace'in adını değiştirmek, workspace'i arşivlemek | 403 | ✓ |
| Üye eklemek, çıkarmak, rolünü değiştirmek | 403 | ✓ |
| Workspace'ten ayrılmak | ✓ | ✓ (son OWNER değilse, §4 WM4) |
| Project oluşturmak ve düzenlemek | ✓ | ✓ |
| Project arşivlemek | 403 | ✓ |
| Todo oluşturmak, düzenlemek, durumunu değiştirmek, tag takmak / çıkarmak | ✓ | ✓ |
| Todo silmek | yalnız kendi oluşturduğunu | ✓ |
| Tag oluşturmak ve düzenlemek | ✓ | ✓ |
| Tag silmek | 403 | ✓ |
| Todo'ya üye atamak, atamayı kaldırmak | ✓ | ✓ |

Kontroller **service'te**, use-case başında yapılır (`requireMember`, `requireOwner`). Genel bir izin framework'ü
(permission tablosu, ACL) kurulmaz; tablo küçüktür ve kodda okunur kalmalıdır.

### Ortak kurallar (bütün entity'ler)

| Konu | Kural | Neden |
|---|---|---|
| Kimlik | UUID v7, uygulama üretir (Hibernate `@UuidGenerator`, `persist` anında), DB üretmez | Id INSERT'ten önce bilinir; aynı transaction'daki başka bir kayıt (ör. outbox olayı) onu kullanabilir. Zamana göre sıralı olduğu için index dostudur. Tahmin edilemez, sıralı sayı gibi "kaç kayıt var"ı sızdırmaz |
| Zaman | Java'da `Instant`, DB'de saat dilimli zaman damgası; her şey UTC | Saat dilimi dönüşümü istemcinin işi. Sunucu tek bir mutlak zaman bilir |
| `createdAt` / `updatedAt` | Değişen her entity'de var, zorunlu. Kod elle yazmaz, JPA auditing yazar; zamanı enjekte edilen `Clock` verir | Elle yazılan zaman unutulur. `Clock` testte sabitlenebilir |
| Enum'lar | Adıyla (metin) saklanır, sırasıyla (ordinal) değil. İzin verilen değerler DB'de de kısıtlanır | Enum'a araya değer eklenince ordinal veriyi sessizce bozar |
| Metin alanları | Baştaki / sondaki boşluk kırpılır. "Boş olamaz" = kırpıldıktan sonra en az bir karakter. İsteğe bağlı metinlerde boş string `null` sayılır | `"   "` başlıklı bir todo anlamsızdır. `""` ile `null`'ın iki ayrı "yok" anlamı taşımaması gerekir |
| Tekillik | "Aynı workspace'te aynı ad" kuralları büyük / küçük harf duyarsızdır ("Tez" = "tez") | Kullanıcı gözüyle aynı ad |
| Aynı workspace | İki kaydı bağlayan her ilişki (todo → project, etiketleme, atama) DB'de **composite FK** ile aynı workspace'e kilitlenir | Kod bir kontrolü unutursa bile workspace'ler arası bağlantı DB'ye giremez |
| Şema | Flyway migration'larıyla kurulur. Hibernate yalnız doğrular, şema üretmez | Şema kodla birlikte versiyonlanır, her ortamda aynıdır |
| Migration | Commit edilmiş migration bir daha değişmez; düzeltme yeni migration'dır | Flyway checksum'ı uygulanmış migration'ın değiştiğini yakalar ve uygulamayı açmaz |
| Constraint adları | `pk_`, `uq_`, `fk_`, `ck_` + tablo + anlam (ör. `uq_users_email`) | Hata mesajında hangi kuralın çiğnendiği okunur; kod da hatayı adına göre ayırt edebilir |
| Silme | User kapatılır; Workspace ve Project arşivlenir; Todo, Tag, TodoTag, TodoAssignee ve WorkspaceMember gerçekten silinir | Bkz. her entity'nin "Kararlar" bölümü |
| Arşivlenmiş workspace | Salt okunurdur: içinde hiçbir oluşturma, güncelleme, silme, etiketleme, atama ya da üye değişikliği yapılamaz (409). Tek istisna üyenin kendi ayrılması | Arşiv "bitti, dokunma" demektir; kuralı her entity'de ayrı ayrı düşünmek yerine workspace düzeyinde tek bir kural |

### Kural katmanları: bir kural nerede korunur?

Her kuralın bir "nerede korunur" satırı var. Dört katman:

| Katman | Ne yakalar | Ne yakalayamaz | Örnek |
|---|---|---|---|
| **İstek (Bean Validation)** | Biçim: zorunlu mu, uzunluk, email biçimi, regex. DB'ye gitmeden, ucuz, alan bazında 400 | DB'deki duruma bağlı her şey: "bu email kayıtlı mı?" | `title` boş → 400 |
| **Domain (entity / service)** | İş kuralları, durum geçişleri, rol kontrolü: "CANCELLED bir todo doğrudan DONE olamaz", "MEMBER project arşivleyemez" | Eşzamanlı iki isteğin yarışı (kilit olmadan) | geçersiz geçiş → 409 |
| **Sorgu** | Workspace sınırı: kayıt `id + workspaceId` ile, workspace üyelikle aranır | — | üyesi olunmayan workspace'in todo'su → 404 |
| **DB constraint** | Son savunma hattı: tekillik, CHECK, FK (composite dahil), NOT NULL. Yarışı da yakalar | Kullanıcıya güzel mesaj vermez, hatayı uygulama çevirir | aynı anda iki kayıt, aynı email → biri 409 |

Bir kural birden fazla katmanda durabilir ve çoğu zaman durmalıdır. Örneğin "email tekil" kuralı:
- Service önce kontrol eder, böylece kullanıcıya düzgün bir 409 verir.
- DB yine UNIQUE tutar, çünkü iki eşzamanlı kayıt service kontrolünü aynı anda geçebilir.

**"Java'da zaten kontrol ediyorum" diye DB constraint'i kaldırılmaz.**

Bazı kurallar DB constraint'i ile ifade edilemez. "Workspace'in en az bir OWNER'ı olmalı" bir satırın değil satırlar
kümesinin kuralıdır; CHECK bunu göremez. Böyle bir kuralı yarışa karşı korumanın yolu kilittir (§4 "Eşzamanlılık").

### Kapsam dışı

Davet / email akışı (OWNER yalnız sistemde zaten kayıtlı kullanıcıyı ekler); ADMIN ya da sistem geneli rol; kişisel
otomatik workspace; workspace'ler arası taşıma; e-posta doğrulama ve parola sıfırlama; dosya eki, yorum, bildirim,
hatırlatma, tekrarlayan görev; mobil uygulama; microservice; Kubernetes. Keycloak'ın sunup bu projede açılmayan
özellikleri: sosyal giriş (Google, GitHub), çok faktörlü giriş, e-posta doğrulama ve parola sıfırlama (SMTP gerekir),
özelleştirilmiş giriş teması. Kimlik doğrulama baştan Keycloak'tadır (karar 2026-12-03). Redis (§13) ve Kafka (§14) v1'in parçasıdır (karar 2026-11-30). Public HTTPS deploy (karar 2026-11-24) ile GitHub Actions'la ücretsiz sunucuya deploy
ve React web arayüzü (karar 2026-11-26) v1'in parçasıdır (§11, §12).

### Teknoloji

| Alan | Seçim |
|---|---|
| Dil / build | Java 21, Maven |
| Framework | Spring Boot 4.2 (Framework 7.1, Security 7.2) |
| Web | Spring Web MVC, Bean Validation, `ProblemDetail` |
| Persistence | PostgreSQL 17, Flyway, Spring Data JPA (Hibernate 7.4) |
| Kimlik | Keycloak 26 (OIDC; tek realm), Spring Security OAuth2 Resource Server (JWT, RS256), Admin API için Spring Security OAuth2 Client + `RestClient` |
| Cache ve rate limit | Redis, Spring Data Redis (§13) |
| Mesajlaşma | Apache Kafka (KRaft, tek broker), Spring for Apache Kafka (§14) |
| Test | JUnit 5, Spring Boot Test, Spring Security Test (`jwt()`), Testcontainers (PostgreSQL, Redis, Kafka, Keycloak), Awaitility |
| Paket ve canlı | springdoc-openapi, Docker, GitHub Actions (CI ve CD), GitHub Container Registry (GHCR) |
| Sunucu | Oracle Cloud Always Free VM (ARM, Ubuntu), Docker Compose (app, PostgreSQL, Redis, Kafka, Keycloak), Caddy (reverse proxy + otomatik HTTPS) (§11) |
| Frontend | React, TypeScript, Vite (§12) |

---

## 2. Kullanıcı (User)

> Adımlar: **S4** (tablo, ilk istekte oluşma, profil eşitleme, `/me`), **S6** (hesap kapatma), **M2** (hesap kapatmanın
> üyeliklere etkisi). Genel kurallar: §1. Kimlik doğrulama: §3.

### Nedir

Keycloak'ta hesabı olan kişinin uygulamadaki kaydı. Workspace'lere üye olur, todo oluşturur, todo'lara atanır.

Hesabın asıl sahibi Keycloak'tır: kayıt, parola, giriş ve oturum oradadır. Uygulama yalnız kendi ihtiyacını tutar:
- Keycloak'taki kimlik (`sub`),
- email ve görünen adın kopyası,
- hesabın uygulamadaki durumu.

Bu kayıt olmasaydı üyelik, atama ve "oluşturan" bilgisi DB'de bir FK'ye bağlanamazdı (bkz. Kararlar).

### Yaşam döngüsü

```text
  API'ye ilk istek               hesap kapatma (DELETE /api/users/me)
 ──────────────────▶ ACTIVE ─────────────────────────────────────▶ DEACTIVATED
 (JIT provisioning)
```

- Keycloak'ta kaydolmak uygulamada kayıt açmaz. Kayıt, kullanıcının geçerli bir token'la API'ye yaptığı **ilk istekte**
  açılır (just-in-time provisioning).
- Hesap kapatılınca `DEACTIVATED` olur, Keycloak'taki hesap da devre dışı bırakılır. v1'de geri dönüş yok.
- Kullanıcı **silinmez**. Oluşturduğu todo'lar workspace'te kalır, "oluşturan" bilgisi korunur.

### Kurallar

| # | Kural |
|---|---|
| U1 | Kullanıcı Keycloak'taki kimliğiyle, yani token'ın `sub` claim'iyle tanınır. `sub` tekildir ve değişmez. Email tanıtıcı değildir, çünkü Keycloak'ta değiştirilebilir |
| U2 | Kayıt ilk istekte açılır. Aynı kullanıcının eşzamanlı ilk istekleri **tek** kayıt üretir: ikisi de "yok" görse bile ikinci istek hata almaz, var olan kaydı kullanır (§3 "İlk istekte kullanıcı") |
| U3 | Email ve görünen ad token'dan kopyalanır (`email`, `name`; `name` yoksa `preferred_username`). Token'daki değer kayıttakinden farklıysa kayıt güncellenir. Email küçük harfle saklanır |
| U4 | Email sistemde tekildir ve büyük / küçük harf duyarsızdır. Keycloak da realm'de tekil email zorunlu tutar; DB tekilliği son savunmadır. Eşitlemede çakışma olursa (nadir: biri email'ini, başka birinin henüz eşitlenmemiş eski email'ine çevirmiş) eski değer kalır, WARN loglanır, istek başarısız olmaz |
| U5 | Görünen ad kırpılır; 1–100 karakterdir. Token'daki ad 100 karakterden uzunsa kısaltılır |
| U6 | Parola, kayıt ve giriş kuralları Keycloak'ın realm ayarlarındadır (parola politikası, brute-force koruması; §3). Uygulama parolayı hiç görmez |
| U7 | `DEACTIVATED` kullanıcının geçerli token'la gelen her isteği **401** alır. Kullanıcı kaydı her istekte okunduğu için (§3) kapatma anında geçerlidir; token'ın süresinin dolması beklenmez |
| U8 | Hesap kapatılınca Keycloak'taki hesap devre dışı bırakılır ve bütün oturumları kapatılır (Admin API, S6). Bu çağrı DB transaction'ının **dışında**, commit'ten sonra yapılır. Başarısız olursa uygulama tarafı yine kapalıdır (U7); hata ERROR loglanır |
| U9 | Kapalı hesabın email'iyle yeniden kayıt olunamaz: Keycloak'taki devre dışı hesap email'i tutmaya devam eder |
| U10 | Hesap kapatılırken kullanıcı, **başka üyesi olan** bir workspace'in son OWNER'ıysa kapatma reddedilir (409): önce başka birini OWNER yapmalıdır (M2) |
| U11 | Hesap kapatılınca kullanıcının bütün üyelikleri ve atamaları aynı transaction'da kaldırılır (M2). Tek üyesi olduğu workspace'ler üyesiz kalır; DB'de durur, kimse erişemez |
| U12 | Kapalı kullanıcı ya da uygulamada hiç kaydı olmayan (API'ye hiç istek yapmamış) kişi workspace'e eklenemez: 404, "böyle bir kullanıcı yok" ile aynı |

### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural | Geçerli | Geçersiz |
|---|---|---|:-:|---|---|---|
| `id` | Uygulamadaki kimlik | UUID | ✓ | v7, uygulama üretir, değişmez. Diğer tablolar buna bağlanır, `sub`'a değil | `0193…` | — |
| `keycloakId` | Keycloak'taki kimlik (`sub`) | UUID | ✓ | tekil, değişmez (U1) | `5f1c…` | — |
| `email` | Email kopyası | metin ≤ 320 | ✓ | U3, U4; saklanan değer her zaman küçük harf | `ayse@mail.com` | `Ayse@Mail.com` (saklanan değer olarak) |
| `displayName` | Görünen ad kopyası | metin ≤ 100 | ✓ | U5 | `Ayşe Y.` | `""`, `"   "` |
| `status` | Uygulamadaki hesap durumu | enum `UserStatus` | ✓ | `ACTIVE`, `DEACTIVATED` | `ACTIVE` | `active`, `DELETED` |
| `createdAt` | İlk istek zamanı | Instant | ✓ | auditing yazar, bir daha değişmez | | |
| `updatedAt` | Son değişiklik | Instant | ✓ | auditing yazar | | |

Parola ya da parola hash'i alanı **yoktur**. Kullanıcı tablosu S4'te doğar; o ana kadar uygulamada kullanıcı kavramı
yoktur, istek yalnız token'daki `sub` ile tanınır. Üyelik tablosu ve todo'nun "oluşturan" kolonu M1'de, dolu tablolara
eklenir: "dolu bir tabloya zorunlu kolon nasıl eklenir?" sorusu orada konuşulur.

### Kural nerede korunur

| Kural | Keycloak | Domain / service | DB |
|---|:-:|:-:|:-:|
| `sub` tekil (U1) | ✓ üretir | ✓ kullanıcı `sub` ile aranır | ✓ tekillik |
| Eşzamanlı ilk istekte tek kayıt (U2) | | ✓ koşullu eklemenin sonucu (1 / 0) | ✓ tekillik, eklemenin koşulu atomik |
| Email küçük harf (U3) | ✓ kendisi de küçük harfe çevirir | ✓ normalize | ✓ "küçük harfe çevrilmiş haline eşit olmalı" kısıtı |
| Email tekil (U4) | ✓ realm ayarı | ✓ eşitlemedeki çakışma yakalanır | ✓ tekillik |
| Görünen ad (U5) | | ✓ kırpma, kısaltma | ✓ "boşluk dışı en az bir karakter" kısıtı |
| Parola, giriş (U6) | ✓ | | |
| Kapalı kullanıcı 401 (U7) | | ✓ her istekte kullanıcı okunur | |
| Keycloak'ta devre dışı bırakma (U8) | ✓ Admin API | ✓ commit'ten sonra çağrılır | |
| Son OWNER kapatamaz, üyelikler kalkar (U10, U11) | | ✓ tek transaction, workspace kilidiyle (§4) | ✓ FK: atama varken üyelik silinemez |

### İlişkiler

- WorkspaceMember, TodoAssignee ve todo'nun "oluşturan" alanı kullanıcıya bağlıdır. Kullanıcı bunlara **navigasyon
  tutmaz**: `User` entity'sinde `List<WorkspaceMember>` yoktur. "Benim workspace'lerim" bir sorgudur.
- Bağlı kayıtlar kullanıcıyı uygulamanın id'si olarak (`userId`) tutar ve DB'de FK ile kullanıcıya bağlanır.
- Keycloak hesabıyla bağ yalnız `keycloakId`'dir; DB'ler arası FK yoktur.

### Kararlar

- **Kullanıcının kopyasını tutmak.** Alternatif: uygulamada kullanıcı tablosu tutmamak, üyelik ve atamalarda yalnız
  `sub`'ı saklamak, adları Keycloak'tan sormak. Bunun üç bedeli olurdu:
  - FK yok: bir üyelik var olmayan bir kullanıcıya işaret edebilir;
  - üye listesindeki her ad için Keycloak'a ağ çağrısı gerekir;
  - "email ile üye ekle" Keycloak aramasına bağlanır.

  Kopya bu verileri kendi DB'mizin kurallarıyla tutar. Bedeli: kopya bayatlayabilir; kullanıcının sonraki isteğinde
  düzelir (U3).
- **İlk istekte oluşturmak (JIT), Keycloak olayıyla değil.** Alternatif: Keycloak'ın kayıt olayını dinleyip (event
  listener SPI ya da webhook) kaydı o anda açmak. Bu, Keycloak'a Java eklentisi yazmayı ya da ek bir kanal kurmayı
  gerektirir. JIT basittir. Bedeli: API'ye hiç istek yapmamış biri "email ile üye ekle"de bulunamaz (U12). Gerçekte kişi
  önce giriş yapar, sonra eklenir; kabul edildi.
- **Kendi id'miz ayrı, `sub` ayrı.** Diğer tablolar uygulamanın id'sine bağlanır. Kimlik sağlayıcı değişirse ya da ikinci
  bir sağlayıcı eklenirse yalnız bu tablodaki eşleme değişir, bütün FK'ler değil.
- **Her istekte kullanıcıyı okumak.** Token doğrulaması DB'siz yapılır (§3). Ama `sub` → kullanıcı eşlemesi ve hesap
  durumu için her istekte tek bir indexli sorgu çalışır. Kazancı: kapatılan hesap anında durur (U7), token kara listesi
  gerekmez. Bu sorgunun maliyeti ölçülür; gerekirse R2'deki gibi cache'lenir.
- **Silmek yerine kapatmak.** Silmek, kullanıcının oluşturduğu todo'ların "oluşturan" bilgisini silmeyi ya da boşaltmayı
  gerektirir. Kapatma geri alınabilir bir yol bırakır (v1'de kullanılmasa da). Gerçek bir üründe KVKK / GDPR silme talebi
  ayrı bir anonimleştirme işi olurdu; hem burada hem Keycloak'ta (kapsam dışı).
- **Kapatmada üyelikleri kaldırmak.** Üyelikler kalsaydı üye listelerinde giriş yapamayan "hayalet" üyeler, atanan
  listelerinde iş yapamayacak kişiler görünürdü. Kaldırmak listeleri dürüst tutar. Bedeli: kapatma bir yerine birkaç
  tabloya dokunur; hepsi tek transaction'dadır.
- **Son OWNER kuralı kapatmada da geçerli.** Yoksa ekip, yöneticisi olmayan bir workspace'te kalırdı. Tek üyeli
  workspace'te bu sorun yok (yönetilecek kimse kalmıyor), o yüzden orada kapatma serbest; workspace üyesiz kalır.
- **Keycloak çağrısı commit'ten sonra.** Transaction içinde dış ağ çağrısı yapılmaz (`CLAUDE.md`). Ayrıca önce Keycloak'ta
  kapatıp sonra DB rollback olsaydı kullanıcı Keycloak'ta kilitli, uygulamada açık kalırdı. Ters sıradaki hata (DB'de
  kapalı, Keycloak'ta açık) zararsızdır: kullanıcı giriş yapabilir ama API her isteğini 401 ile reddeder (U7). Başarısız
  çağrıyı otomatik yeniden denemek (ör. outbox üzerinden) v1'de kapsam dışı.
- **Boolean değil enum.** `active: boolean` bugün yeter, ama "kilitli" gibi bir üçüncü durum geldiğinde ikinci bir
  boolean'a ve "ikisi birden true olursa?" sorusuna dönüşür.
- **`User` cevabı.** Entity REST cevabı olarak dönmez. `keycloakId` ve `status` dışarı sızmasın, cevap şekli de tablo
  şekline bağlı kalmasın diye ayrı bir response DTO kullanılır.

---

## 3. Kimlik doğrulama: Keycloak ve resource server

> Adımlar: **S1** (filter chain), **S2** (local Keycloak, realm), **S3** (resource server: token doğrulama), **S4** (ilk
> istekte kullanıcı, `/me`), **S5** (oturumun yaşam döngüsü Keycloak'ta: PKCE, refresh rotation, logout, brute-force),
> **S6** (hesap kapatma, Admin API). Kullanıcı kuralları: §2. Yetki (üyelik, rol): §1 ve §4, M adımlarında. Uçlar: §9.
> Karar 2026-12-03: kimlik doğrulama baştan Keycloak'ta. Kendi auth akışımızın tasarımı (Argon2, kendi JWT'miz, refresh
> token rotation, reuse detection) spec v10'da, git geçmişinde.

### Kavramlar

- **Authentication (kimlik doğrulama):** "Sen kimsin?" Parolayla giriş Keycloak'ta yapılır. API yalnız Keycloak'ın
  imzaladığı access token'ı doğrular; parola, login ucu ya da oturum tutmaz.
- **Authorization (yetki):** "Bunu yapabilir misin?" Bu projede sistem geneli rol yok. Yetki, workspace üyeliği ve
  workspace içindeki roldür (§1); uygulamada her istekte okunur. Keycloak'ın realm ve client rolleri kullanılmaz.
- **OAuth2 / OIDC rolleri bu projede:**

| Rol | Kim |
|---|---|
| Resource owner | Kullanıcı |
| Authorization server (OpenID Provider) | Keycloak, `deeptodo` realm'i |
| Client | React arayüzü (`deeptodo-web`, public client, PKCE) |
| Resource server | DeepToDo API |

- **Üç token:**

| | Access token | Refresh token | ID token |
|---|---|---|---|
| Kim üretir | Keycloak | Keycloak | Keycloak |
| Biçim | JWT, RS256 | istemci için opaque | JWT |
| Ömür | 5 dk | SSO oturumuna bağlı (§ "Keycloak yapılandırması") | kısa |
| Nerede durur | arayüzün belleği | arayüzün belleği (§12 FE1) | arayüzün belleği |
| Kime gider | API'ye, her istekte | yalnız Keycloak'ın token ucuna | hiçbir yere; arayüz kullanıcıyı tanımak ve logout için okur |
| Nasıl doğrulanır | API: imza (Keycloak'ın public key'i) + claim'ler; **DB'ye gitmez** | Keycloak, kendi DB'sinde | arayüz |
| Geri çağrılabilir mi | Hayır, süresi dolana kadar geçerli (ama kapalı hesap U7 ile durur) | Evet: logout, oturum kapatma, rotation | — |

Neden kısa ömürlü access token: çalınsa bile zarar 5 dakikayla sınırlı kalır. API onu DB'ye sormadan doğrulayabilir.
Uzun ömürlü olan refresh token ise API'ye hiç gitmez ve Keycloak'ta her an iptal edilebilir.

### Keycloak yapılandırması (S2, S5)

Realm'in tanımı repoda bir JSON dosyasıdır (`keycloak/realm-deeptodo.json`); Keycloak açılırken import edilir.
Yapılandırma kodla birlikte versiyonlanır, elle tıklanarak kurulmaz. Dosyada kullanıcı, parola ve client secret
**yoktur**: local test kullanıcıları elle ya da `secrets/`'tan okuyan bir scriptle açılır, secret'lar ortamdan gelir.

| Ayar | Değer | Neden |
|---|---|---|
| Realm | `deeptodo` | Keycloak'ın yönetim realm'i (`master`) uygulama kullanıcılarına kapalı kalır |
| Kayıt | açık | Kullanıcı kendisi kaydolur |
| Giriş | email ile; realm'de tekil email | U4 |
| Parola politikası | en az 8, en fazla 128 karakter | Eski U5'in karşılığı |
| Brute-force koruması | açık; eşik ve bekleme süresi S5'te | Login denemelerini Keycloak sınırlar |
| Access token ömrü | 5 dk | Keycloak'ın varsayılanı; kısa |
| SSO oturumu | boşta kalma 14 gün, en fazla 30 gün (başlangıç önerisi; S5'te kesinleşir) | Refresh token'ların ömrü buna bağlı |
| Refresh token rotation | açık (`revokeRefreshToken`), tekrar kullanım 0 | Her refresh tek kullanımlıktır; kullanılmış token reddedilir |
| `deeptodo-web` | public client; yalnız authorization code + PKCE (`S256` zorunlu); redirect URI'ler ve web origin'ler açıkça listelenir (joker yok); parolayla token alma kapalı | Tarayıcıdaki uygulama secret saklayamaz; PKCE çalınan `code`'u işe yaramaz kılar |
| `deeptodo-dev-cli` | **yalnız local realm'de**; parolayla token alma (direct access grant) açık | curl ile denemek için. Production realm'inde yok |
| `deeptodo-api-admin` | confidential client, yalnız service account (client credentials); yalnız kullanıcı yönetimi yetkisi | API'nin hesap kapatmada Admin API'yi çağırması (S6). Secret ortamdan gelir |
| Audience | `deeptodo-api` adında bir client scope; audience mapper ile `deeptodo-web` ve `deeptodo-dev-cli` token'larının `aud`'una `deeptodo-api` yazar | API yalnız kendisi için üretilmiş token'ı kabul eder (S3). Keycloak bunu varsayılan olarak yazmaz |

### Akışlar

#### Kayıt ve giriş (S2, S5; arayüzde F1)

1. Arayüz kullanıcıyı Keycloak'ın authorization ucuna yönlendirir (`response_type=code`, `code_challenge`,
   `code_challenge_method=S256`, `state`, `nonce`).
2. Kullanıcı Keycloak'ın sayfasında kaydolur ya da giriş yapar. Parolayı yalnız Keycloak görür.
3. Keycloak `code` ile arayüze geri döner. Arayüz `code` + `code_verifier` ile token ucundan access, refresh ve ID
   token'ı alır.
4. Bilinmeyen email, yanlış parola ve kapalı hesap Keycloak'ın sayfasında aynı mesajı verir. Brute-force eşiği aşılınca
   hesap geçici olarak kilitlenir.

API bu akışın hiçbir adımında yoktur. Register, login, refresh ve logout uçları API'de **yoktur**.

#### Korumalı istek (S3, S4)

1. İstemci `Authorization: Bearer <access token>` gönderir.
2. Spring Security token'ı doğrular:
   - imza: Keycloak'ın JWKS ucundaki public key, token header'ındaki `kid` ile seçilir; `alg` yalnız RS256;
   - `iss`: realm'in adresi;
   - `aud`: `deeptodo-api` içermeli;
   - `exp`: 60 sn saat farkı payıyla.

   JWKS ilk doğrulamada çekilir ve cache'lenir; tanınmayan bir `kid` gelince yeniden çekilir (key rotation).
3. Token yok ya da geçersizse 401 + `WWW-Authenticate: Bearer …`. Bu adımda DB'ye gidilmez.
4. Token geçerliyse `sub` ile kullanıcı okunur; yoksa açılır ("İlk istekte kullanıcı"). Kullanıcı `DEACTIVATED` ise 401
   (U7). Kullanıcı isteğin `CurrentUser`'ı olur. Bunun Spring'de nerede yapılacağı (`JwtAuthenticationConverter`, ayrı bir
   filter ya da argument resolver) S4'ün planında seçilir.
5. İstek bir workspace'e dokunuyorsa üyelik ve rol service'te okunur (M1'den itibaren).

#### İlk istekte kullanıcı (S4)

1. Kullanıcı `sub` ile aranır. Varsa ve token'daki email / ad farklıysa kayıt güncellenir (U3); istek devam eder.
2. Yoksa tek bir **koşullu ekleme** çalışır: "bu `sub` ile kayıt yoksa ekle, varsa hiçbir şey yapma".
   - 1 satır eklendi: kaydı bu istek açtı.
   - 0 satır eklendi: eşzamanlı başka bir istek az önce açtı; kayıt yeniden okunur.
3. İstek hiçbir durumda tekillik ihlali yüzünden 409 ya da 500 almaz.

"Önce bak, yoksa ekle" iki adımdır: aynı kullanıcının iki sekmesi aynı anda ilk isteği atarsa ikisi de "yok" görür.
Tek ifadelik koşullu ekleme bu yarışı DB'de atomik olarak çözer. Alternatif, tekillik exception'ını yakalayıp kaydı
yeniden okumaktır. Bu da çalışır, ama exception transaction'ı rollback-only yapar (aynı transaction'da devam edilemez)
ve niyeti daha az açık anlatır.

#### Refresh, reuse ve logout (S5; Keycloak ve arayüz)

- **Refresh:** Access token'ın süresi dolmadan arayüz, refresh token'la Keycloak'tan yenisini alır. API bu akışta yoktur.
- **Rotation:** Her refresh yeni bir refresh token verir; eskisi bir daha kullanılamaz. Kullanılmış bir refresh token
  tekrar gelirse Keycloak reddeder. Bu durumda oturumu da kapatıp kapatmadığı S5'te denenerek görülür. (Kendi
  tasarımımızda bütün aile iptal ediliyordu; fark orada konuşulur.)
- **İki sekme aynı anda refresh:** Rotation yüzünden ikincisi reddedilir. Arayüz aynı anda tek bir refresh yapar (§12 FE3).
- **Logout:** Arayüz kullanıcıyı Keycloak'ın end-session ucuna yönlendirir (`id_token_hint`,
  `post_logout_redirect_uri`). SSO oturumu kapanır, refresh token'lar geçersiz olur. Elde kalan access token süresi
  dolana kadar (en fazla 5 dk) API'de geçerlidir.

#### Hesap kapatma — `DELETE /api/users/me` (S6, M2)

1. Access token gerekir. Transaction içinde kullanıcı `DEACTIVATED` olur. M2'den itibaren aynı transaction'da üyelikler
   ve atamalar kaldırılır; son OWNER kuralı (U10) çiğneniyorsa 409.
2. Commit'ten sonra API, Keycloak'ın Admin API'siyle kullanıcıyı devre dışı bırakır ve oturumlarını kapatır (U8).
   Bunun için `deeptodo-api-admin` client'ıyla client credentials token'ı alır (Spring Security OAuth2 Client) ve
   `RestClient` ile çağırır.
3. Cevap 204. Admin API çağrısı başarısız olsa da cevap 204'tür: uygulama tarafı kapalıdır (U7); hata ERROR loglanır.

### Access token içeriği (S3)

Token'ı Keycloak üretir. API'nin baktığı claim'ler:

| Claim | Değer | API ne yapar |
|---|---|---|
| `iss` | realm'in adresi: local'de `http://localhost:8180/realms/deeptodo`, production'da `https://<domain>/auth/realms/deeptodo` | eşleşmeli |
| `aud` | `deeptodo-api`'yi içermeli (dizi olabilir) | eşleşmeli |
| `exp`, `iat` | | `exp` zorunlu |
| `sub` | Keycloak'taki kullanıcı id'si (UUID) | kullanıcıyı bulur ya da açar (U1, U2) |
| `email`, `name`, `preferred_username` | | kopyayı eşitler (U3) |
| `realm_access`, `resource_access` | Keycloak rolleri | **kullanılmaz** |

**Token'da olmayan ve olmayacak olanlar:** workspace üyelikleri ve rolleri. Keycloak'ın rolleri sistem geneli rollerdir;
bu projede sistem geneli rol yok (§1). Üyelik ve rol ise değişen veridir; token'a yazılsaydı rolü düşürülen biri token'ın
süresi dolana kadar OWNER kalırdı.

JWT şifreli değildir, yalnız imzalıdır; içini herkes okuyabilir. Token'lar local'de çözülerek incelenir (jwt.io gibi bir
siteye yapıştırılmaz).

### Key yönetimi

- İmza key'leri Keycloak'tadır (realm key'leri, RS256). Uygulamada private key yoktur; `secrets/`'ta JWT key'i tutulmaz.
- Rotation Keycloak'ta yapılır: yeni key eklenir, eskisi pasifleştirilir. API yeni `kid`'i görünce JWKS'i yeniden çeker.
  Eski key pasifken onunla imzalanmış token'lar doğrulanmaya devam eder; key silinince 401 alırlar. S3'te denenir.

### Hata modları (S adımlarında denenerek gösterilir)

| Durum | Sonuç |
|---|---|
| Keycloak kapalı, yeni giriş | Arayüz giriş yapamaz. API etkilenmez |
| Keycloak kapalı, istek geçerli token'la geliyor | JWKS cache'teyse doğrulama geçer. Uygulama yeni açıldıysa ya da `kid` tanınmıyorsa JWKS çekilemez; 401 mi 500 mü döndüğü ve nedeni S3'te gösterilir |
| DB kapalı, istek geçerli token'la geliyor | Token doğrulaması geçer; S4'ten sonra kullanıcı okunamaz, 500 / 503 |
| `alg=none` ya da HS256'ya çevrilmiş token | 401 |
| Başka key ile imzalanmış token, aynı `kid` | 401 (imza tutmaz) |
| `aud`'da `deeptodo-api` yok (audience mapper'ı olmayan bir client'ın token'ı) | 401 |
| Başka realm'in token'ı (`iss` farklı) | 401 |
| ID token, Bearer olarak | 401 (`aud`'u `deeptodo-web`) |
| Süresi 30 sn önce dolmuş token | 200 (60 sn saat farkı payı) |
| Süresi 2 dk önce dolmuş token | 401 |
| Aynı `sub` ile ilk kez 10 paralel istek | 10 × 200; kullanıcı tablosunda tek satır |
| Kapatılmış hesabın, süresi dolmamış token'ı | 401 |
| Kullanılmış refresh token Keycloak'a tekrar | Keycloak reddeder (`invalid_grant`) |

### Kararlar

- **Keycloak, kendi auth'umuz değil** (karar 2026-12-03, Onat). Gerçek projelerde kimlik bir kimlik sağlayıcıda durur;
  kayıt, parola saklama, oturum, brute-force ve token üretimi yeniden yazılmaz. Bedelleri:
  - Keycloak'ı işletmek bizim işimiz: bellek (JVM), kendi DB'si ve yedeği, sürüm yükseltme, realm dosyasının bakımı;
  - auth'un içi (parola hash'i, refresh rotation'ın SQL'i) bu projede yazılmaz; Keycloak'ın ayarları ve davranışı
    denenerek öğrenilir (S5);
  - arayüz OIDC akışı ister (§12).
- **Doğrulama Resource Server'ın yerleşik JWT desteğiyle.** Özel bir JWT filter'ı yazılmaz: imza, `kid` seçimi, JWKS
  cache'i ve claim doğrulaması Spring Security'de hazır ve test edilmiştir. Bizim eklediğimiz yalnız `aud` kontrolü ve
  `sub` → kullanıcı eşlemesidir.
- **`issuer-uri` ile yapılandırma.** Spring JWKS adresini Keycloak'ın discovery belgesinden bulur ve `iss`'i kendiliğinden
  doğrular. Keycloak'a ne zaman (açılışta mı, ilk istekte mi) gidildiği ve Keycloak kapalıyken uygulamanın açılıp
  açılmadığı S3'te gösterilir.
- **Stateless.** API'de HTTP session yoktur; her istek kendi token'ıyla gelir.
- **CSRF koruması kapalı.** API cookie ile kimlik doğrulamaz; token `Authorization` header'ında taşınır ve tarayıcı onu
  başka bir sitenin isteğine kendiliğinden eklemez. Keycloak'ın kendi sayfaları CSRF'e karşı kendi korumasını taşır.
- **Keycloak rolleri kullanılmaz.** Sistem geneli rol yok; workspace rolü üyelikten okunur (§1). Token'daki
  `realm_access` authority'ye çevrilmez.

---

## 4. Workspace ve üyelik

> Adımlar: **J2** (workspace tablosu, entity, service, arşiv; henüz üyelik yok), **W1** (REST), **M1** (üyelik,
> oluşturanın OWNER olması, üyeliğe göre erişim), **M2** (üye yönetimi, roller, son OWNER). Genel kurallar: §1.

### Workspace

#### Nedir

Bir ekibin çalışma alanı: "Tez Ekibi", "Ev", "Startup". Project, todo ve tag'ler bir workspace'e aittir. Workspace bütün
yetki kontrollerinin ve sorguların **sınırıdır**: bir kayda erişim, o kaydın workspace'ine üyelikle başlar.

#### Yaşam döngüsü

```text
 oluştur               arşivle (POST /api/workspaces/{id}/archive)
─────────▶ ACTIVE ─────────────────────────────────────────────────▶ ARCHIVED
```

- Workspace **silinmez**, arşivlenir. v1'de arşivden çıkarma yok.
- Arşivlenmiş workspace **salt okunurdur** (§1 "Ortak kurallar"). Üyeler görmeye devam eder; tek yazma işlemi üyenin kendi
  ayrılmasıdır.

#### Kurallar

| # | Kural |
|---|---|
| WS1 | Ad kırpılır; kırpıldıktan sonra 1–120 karakterdir. Ad tekil **değildir**: iki ekip de "Tez" adında workspace açabilir |
| WS2 | Yeni workspace `ACTIVE` başlar |
| WS3 | Workspace'i oluşturan, aynı transaction'da onun ilk OWNER'ı olur (M1). Workspace üyeliksiz yaratılamaz |
| WS4 | Arşivlenmiş workspace'te yazma işlemi → 409 (§1). Zaten arşivlenmiş workspace'i arşivlemek hata değildir (204, değişiklik yok) |
| WS5 | Ad değiştirme ve arşivleme yalnız OWNER'ın işidir; MEMBER → 403 (M2) |
| WS6 | Listeleme yalnız isteği yapanın üyesi olduğu workspace'leri döner (M1). Varsayılan olarak yalnız `ACTIVE`; `?status=ARCHIVED` ile arşiv görülür. Sıra: ada göre |
| WS7 | Üye olunmayan workspace her uçta 404 (M1) |

#### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural | Geçerli | Geçersiz |
|---|---|---|:-:|---|---|---|
| `id` | Kimlik | UUID | ✓ | v7 | | |
| `name` | Ad | metin ≤ 120 | ✓ | WS1 | `Tez Ekibi` | `""`, `"   "` |
| `status` | Durum | enum `WorkspaceStatus` | ✓ | `ACTIVE`, `ARCHIVED` | | `DELETED` |
| `createdAt`, `updatedAt` | | Instant | ✓ | auditing | | |

Cevapta ayrıca isteği yapanın bu workspace'teki rolü (`myRole`) döner (M1'den itibaren); bu bir kolon değil, üyelikten gelir.

### Üyelik (WorkspaceMember)

#### Nedir

"Şu kullanıcı şu workspace'in şu rolde üyesi" kaydı. User ile Workspace arasındaki çoka-çok ilişkinin kendisi; kendi
verisi (rol, katılma zamanı) ve kuralları olduğu için açık bir entity'dir.

#### Yaşam döngüsü

```text
 workspace oluşturma (OWNER olarak) / OWNER'ın eklemesi
─────────▶ üye ──── rol değişikliği (OWNER ⇄ MEMBER) ────┐
            │                                           │
            └──── çıkarılma / ayrılma / hesap kapatma ──┴──▶ (satır silinir)
```

Üyelik **gerçekten silinir**. Yeniden eklenen kullanıcı yeni bir üyelik satırı alır.

#### Kurallar

| # | Kural |
|---|---|
| WM1 | Bir kullanıcı bir workspace'te en fazla bir kez üyedir. Zaten üye olanı eklemek → 409 |
| WM2 | Üye ekleme email ile yapılır; email küçük harfe çevrilir (U3). Uygulamada kaydı olmayan (API'ye hiç istek yapmamış) ya da kapalı kullanıcı → 404 (U12). Rol verilmezse `MEMBER` |
| WM3 | **Üyesi olan her workspace'in en az bir OWNER'ı vardır.** Son OWNER'ın rolü düşürülemez, çıkarılamaz, kendisi ayrılamaz → 409. Birden çok OWNER olabilir |
| WM4 | Her üye kendi üyeliğini silerek ayrılabilir (WM3'e tabi). Arşivlenmiş workspace'ten de ayrılabilir |
| WM5 | Başka bir üyeyi ekleme, çıkarma ve rolünü değiştirme yalnız OWNER'ın işidir; MEMBER → 403 |
| WM6 | Bir üye çıkarılınca ya da ayrılınca, o workspace'teki bütün atamaları aynı transaction'da kaldırılır, sonra üyelik silinir (§8 AS4). Oluşturduğu todo'lar kalır |
| WM7 | Aynı role "değiştirme" (MEMBER → MEMBER) hata değildir, hiçbir şey değiştirmez |
| WM8 | Üye listesi workspace'in her üyesine açıktır; sıra: önce OWNER'lar, sonra görünen ada göre |

#### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural |
|---|---|---|:-:|---|
| `id` | Kimlik | UUID | ✓ | v7 |
| `workspace` | Workspace | Workspace | ✓ | `@ManyToOne`, LAZY; değişmez |
| `userId` | Üye | UUID | ✓ | var olan bir kullanıcı; değişmez |
| `role` | Rol | enum `WorkspaceRole` | ✓ | `OWNER`, `MEMBER` |
| `joinedAt` | Katılma zamanı | Instant | ✓ | |
| `updatedAt` | Son rol değişikliği | Instant | ✓ | auditing |

`joinedAt`, "oluşturma zamanı"nın domain'deki adıdır.

#### Eşzamanlılık: son OWNER

İki OWNER'lı bir workspace'te Ayşe ve Mehmet aynı anda birbirinin rolünü düşürür. İki istek de "başka bir OWNER var mı?"
diye sorar, ikisi de "evet" görür, ikisi de geçer: workspace sıfır OWNER'la kalır. WM3 bir satırın değil satır kümesinin
kuralıdır; ne CHECK ne UNIQUE bunu yakalayabilir. `@Version` da yakalamaz: iki istek **farklı** satırları değiştirir.

Çözüm: üyelik değiştiren her işlem (rol değişikliği, çıkarma, ayrılma, hesap kapatma) önce **workspace satırını
kilitler** (`SELECT … FOR UPDATE`, JPA'da `PESSIMISTIC_WRITE`), sonra OWNER'ları sayar. Aynı workspace'te üyelik
değişiklikleri sıraya girer; ikinci istek birincinin sonucunu görür ve 409 alır. Farklı workspace'ler birbirini beklemez.

#### Kural nerede korunur

| Kural | İstek | Domain / service | Sorgu | DB |
|---|:-:|:-:|:-:|:-:|
| Ad boş olamaz, uzunluk (WS1) | ✓ | ✓ kırpma | | ✓ "boşluk dışı en az bir karakter" kısıtı |
| Status / rol değerleri | ✓ (enum'a çevrilemezse 400) | enum | | ✓ izin verilen değerler |
| Oluşturan OWNER olur (WS3) | | ✓ tek transaction | | |
| Arşivliyken salt okunur (WS4) | | ✓ her yazma use-case'i workspace durumunu kontrol eder | | |
| Üye olmayana 404 (WS7) | | ✓ `requireMember` | ✓ üyelik `workspaceId + userId` ile aranır | |
| OWNER işlemleri (WS5, WM5) | | ✓ `requireOwner` → 403 | | |
| Tek üyelik (WM1) | | ✓ ön kontrol → 409 | | ✓ (workspace, kullanıcı) tekilliği (yarış) |
| En az bir OWNER (WM3) | | ✓ workspace kilidi + OWNER sayımı → 409 | | ✗ ifade edilemez (bkz. üstte) |
| Çıkarılınca atamalar (WM6) | | ✓ tek transaction | | ✓ FK: atama varken üyelik silinemez (sessiz cascade yok) |

#### İlişkiler

- WorkspaceMember → Workspace: `@ManyToOne`, LAZY. WorkspaceMember → User: `userId` (UUID); üye listesinde ad ve email
  gerektiği için listeleme sorgusu kullanıcıyla birleşir (DTO projection), entity navigasyonu gerekmez.
- Workspace → üyeler: **navigasyon yok**. Üye listesi bir sorgudur.
- Workspace → Project / Todo / Tag: navigasyon yok (§5 "Kararlar" ile aynı sebep).
- TodoAssignee, üyeliğe `(workspace, kullanıcı)` çifti üzerinden composite FK ile bağlanır (§8).

#### Kararlar

- **Açık üyelik entity'si, `@ManyToMany` değil.** Rolü ve katılma zamanı olan bir ilişki görünmez bir join tablosuna
  sığmaz. Ayrıca atama, "atanan kişi bu workspace'in üyesi" kuralını DB'de bu tabloya FK ile kurar.
- **İki rol, ADMIN yok.** Yetki tablosu (§1) iki rolle okunur kalıyor. Üçüncü bir rol (ör. "yalnız okuyabilir") gerçek bir
  ihtiyaç doğarsa enum'a eklenir.
- **Birden çok OWNER.** Tek OWNER'da "sahipliği devretmek" ayrı ve atomik bir işlem olurdu (eski OWNER düşer, yeni yükselir).
  Birden çok OWNER'la devretmek iki sıradan işleme iner: önce yeniyi OWNER yap, sonra kendi rolünü düşür ya da ayrıl.
- **Kilit, kuyruk değil.** Son OWNER yarışını DB tetikleyicisiyle (trigger) de çözmek mümkündü; kural Java'dan DB'ye
  taşınırdı ve görünmez olurdu. Workspace satırı üzerinde kısa süreli bir kilit, kuralı service'te ve okunur tutar.
- **Davet yok, doğrudan ekleme.** Davet akışı email göndermeyi, bekleyen davet durumunu ve kabul ucunu getirir. Kapsam dışı
  (§1); OWNER, uygulamada kaydı olan bir kullanıcıyı doğrudan ekler. Kayıt ilk istekte açıldığı için (§2), eklenecek
  kişinin önce bir kez giriş yapmış olması gerekir.
- **Ekleme email'in varlığını OWNER'a sızdırır.** "Bu email'de kullanıcı yok" (404) cevabı, OWNER'ın bir email'in kayıtlı
  olup olmadığını öğrenmesine izin verir. Davet akışı olmadan bundan kaçınmanın yolu yok; OWNER'lık zaten bir güven
  ilişkisi olduğu için kabul edilir.
- **Arşiv salt okunur, ayrılma hariç.** Arşivde kalan bir workspace'ten çıkmak isteyen üyeyi tutmanın bir anlamı yok.
- **Workspace ad tekilliği yok.** Workspace'ler farklı ekiplerin; global bir tekillik "bu ad alınmış" diyerek başka bir
  ekibin varlığını sızdırırdı.
- **Üyelik okuması R2'den itibaren cache'li.** Kaynak yine `workspace_members` tablosudur; Redis yalnız kopyasını tutar ve
  üyeliği değiştiren her işlem commit'ten sonra kopyayı siler (§13 MC3). Üyelik değişince olay da yayınlanır (§14).

---

## 5. Project

> Adımlar: **J3** (tablo, entity, service, arşiv), **W1** (REST), **M1** (üyeliğe göre erişim), **M2** (arşivlemenin
> OWNER'a özel olması).
> Todo ile bağlantısı: §6 TD7–TD8. Genel kurallar: §1.

### Nedir

Workspace içinde todo'ları gruplayan klasör: "Literatür", "Deneyler", "Yazım". Her todo tam olarak bir project'tedir.

### Yaşam döngüsü

```text
 oluştur              arşivle (POST /api/workspaces/{wid}/projects/{id}/archive)
─────────▶ ACTIVE ─────────────────────────────────────────────────────────▶ ARCHIVED
```

- Project **silinmez**, arşivlenir. v1'de arşivden çıkarma yok.
- Arşivlenmiş project'in adı ve açıklaması değişmez, yeni todo alamaz. İçindeki todo'lar yaşamaya devam eder.

### Kurallar

| # | Kural |
|---|---|
| PR1 | Ad kırpılır; kırpıldıktan sonra 1–120 karakterdir |
| PR2 | Aynı workspace'te iki project aynı adı taşıyamaz; büyük / küçük harf duyarsız. **Arşivlenmiş project'ler de adlarını tutar**. Farklı workspace'lerde aynı ad serbesttir |
| PR3 | Açıklama isteğe bağlı, en fazla 1000 karakter; boş string `null` sayılır |
| PR4 | Yeni project `ACTIVE` başlar. Project başka workspace'e taşınamaz |
| PR5 | Arşivlenmiş project'e todo eklenemez ya da taşınamaz → 409 (§6 TD7) |
| PR6 | Arşivlenmiş project güncellenemez → 409. Zaten arşivlenmiş project'i arşivlemek hata değildir (204, değişiklik yok) |
| PR7 | Arşivleme, project'in todo'larına dokunmaz |
| PR8 | Listeleme varsayılan olarak yalnız `ACTIVE` project'leri döner; `?status=ARCHIVED` ile arşiv görülür. Sıra: ada göre |
| PR9 | Arşivleme yalnız OWNER'ın işidir; MEMBER → 403 (M2). Oluşturma ve düzenleme her üyeye açık |
| PR10 | Workspace sınırı: project `id + workspaceId` ile aranır; başka workspace'in project'i 404 |

### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural | Geçerli | Geçersiz |
|---|---|---|:-:|---|---|---|
| `id` | Kimlik | UUID | ✓ | v7 | | |
| `workspace` | Workspace | Workspace | ✓ | `@ManyToOne`, LAZY; değişmez (PR4) | | |
| `name` | Ad | metin ≤ 120 | ✓ | PR1, PR2 | `Literatür` | `""`; aynı workspace'te `literatür` varken `LİTERATÜR` |
| `description` | Açıklama | metin ≤ 1000 | | PR3 | | |
| `status` | Durum | enum `ProjectStatus` | ✓ | `ACTIVE`, `ARCHIVED` | | `DELETED` |
| `createdAt`, `updatedAt` | | Instant | ✓ | auditing | | |

### Kural nerede korunur

| Kural | İstek | Domain | Sorgu | DB |
|---|:-:|:-:|:-:|:-:|
| Ad boş olamaz, uzunluk (PR1) | ✓ | ✓ kırpma | | ✓ "boşluk dışı en az bir karakter" kısıtı |
| Ad tekil, harf duyarsız (PR2) | | ✓ ön kontrol → 409 | | ✓ "workspace + küçük harfe çevrilmiş ad" tekilliği |
| Status değerleri | | enum | | ✓ izin verilen değerler |
| Arşivliyken salt okunur (PR5, PR6) | | ✓ entity metotları (`archive`, `rename`) durumu kontrol eder | | |
| Arşivleme OWNER'da (PR9) | | ✓ `requireOwner` → 403 | | |
| Workspace sınırı (PR10) | | | ✓ `id + workspaceId` | ✓ FK |
| Todo'nun project'i aynı workspace'te | | | | ✓ project'te `(id, workspace)` çifti tekil; todo buna bağlanır |

PR2'deki DB tekilliği bir **ifade üzerinde** kurulur (sütunun kendisi değil, küçük harfe çevrilmiş hali). Bunun nasıl
yapıldığı J3'ün DB konusu. Ad olduğu gibi saklanır ("Literatür"); kullanıcının yazdığı biçim korunur, yalnız tekillik
harf duyarsızdır. Email'den farkı bu: orada saklanan değer zaten küçük harfti (§2).

### İlişkiler

- Project → Workspace: `@ManyToOne`, LAZY. FK project tablosunda.
- Project → Todo'lar: **navigasyon yok** (`List<Todo>` tutulmaz). Bir project'in todo'ları, todo listesinin `projectId`
  filtresiyle gelir. İlişkinin sahibi todo tarafıdır (FK todo tablosunda).

### Kararlar

- **Silmek yerine arşivlemek.** Todo her zaman bir project'te olduğu için, project silmek todo'ların da silinmesi ya da
  başka bir project'e taşınması demektir. Arşivleme bu soruyu ortadan kaldırır ve "bitti ama geçmişini görmek istiyorum"
  ihtiyacını karşılar.
- **`@OneToMany` yok.** Project'in todo listesi sınırsız büyüyebilir. Entity'de bir koleksiyon olarak tutmak, ya yanlışlıkla
  hepsini yüklemeye ya da sayfalanamayan bir listeye götürür. Liste bir sorgunun işidir.
- **Arşivlenmiş adlar tekilliği tutar.** Daha basit: tekillik bir koşula bağlı değil. Alternatif (yalnız aktifler arasında
  tekillik) "kısmi tekillik" gerektirir. Gerçek bir ihtiyaç doğarsa yeni bir migration ile değiştirilir.
- **`(id, workspace)` tekilliği.** `id` zaten tekil olduğu için bu çift de kendiliğinden tekildir. Yeni bir kısıt gibi
  görünse de tek amacı todo'nun composite FK'sine hedef olmaktır.
- **Arşivleme OWNER'da, düzenleme herkeste.** Arşivleme bütün ekibin project'i kullanmasını durdurur; düzenleme (ad,
  açıklama) gündelik bir iştir.

---

## 6. Todo

> Adımlar: **J4** (tablo, entity, durum makinesi, project bağlantısı, `@Version`), **J5** (tag'ler), **J6** (sayfalama,
> sıralama, filtreleme, N+1), **W3** (REST), **W4** (PATCH, version çakışması), **M1** (üyelik, oluşturan),
> **M3** (atananlar). Genel kurallar: §1.

### Nedir

Yapılacak bir iş. Projenin merkezi: workspace, project, tag ve atama todo'ları düzenlemek ve paylaşmak için var.

### Yaşam döngüsü: durum makinesi

```text
oluştur ─▶ TODO
           açık işler:       TODO ⇄ IN_PROGRESS
           bitirme:          TODO | IN_PROGRESS ─▶ DONE
           vazgeçme:         TODO | IN_PROGRESS ─▶ CANCELLED
           yeniden açma:     DONE ─▶ TODO | IN_PROGRESS
                             CANCELLED ─▶ TODO
```

| Şuradan → | TODO | IN_PROGRESS | DONE | CANCELLED |
|---|:-:|:-:|:-:|:-:|
| **TODO** | – | ✓ | ✓ | ✓ |
| **IN_PROGRESS** | ✓ | – | ✓ | ✓ |
| **DONE** | ✓ | ✓ | – | ✗ |
| **CANCELLED** | ✓ | ✗ | ✗ | – |

- ✗ olan geçişler **409** döner. İptal edilmiş bir işi tamamlamak için önce yeniden açmak gerekir; tamamlanmış bir işi
  iptal etmek anlamsızdır.
- Aynı duruma "geçiş" (DONE → DONE) hata değildir, hiçbir şey değiştirmez (`completedAt` de değişmez).
- Todo **gerçekten silinir** (hard delete).

### Kurallar

| # | Kural |
|---|---|
| TD1 | Başlık kırpılır; kırpıldıktan sonra 1–200 karakterdir |
| TD2 | Açıklama isteğe bağlı, en fazla 2000 karakter. Boş string `null` sayılır |
| TD3 | Yeni todo `TODO` durumunda ve `MEDIUM` öncelikle başlar (istekte öncelik verilirse o kullanılır; durum verilemez) |
| TD4 | Durum değişiklikleri yalnız yukarıdaki tabloya göre olur |
| TD5 | `completedAt` **yalnız ve her zaman** `DONE` iken doludur. DONE'a girerken o anın zamanı yazılır, DONE'dan çıkarken temizlenir |
| TD6 | `dueAt` isteğe bağlı ve geçmiş olabilir (gecikmiş iş meşrudur) |
| TD7 | Project **zorunludur**. Aynı workspace'in `ACTIVE` bir project'i olmalıdır: başka workspace'in ya da olmayan project 404, arşivlenmiş project 409 |
| TD8 | Todo aynı workspace içinde başka bir project'e taşınabilir (PATCH `projectId`), TD7'ye tabi. Project'i sonradan arşivlenen todo'lar olduğu gibi kalır, düzenlenebilir ve aktif bir project'e taşınabilir. Todo'nun workspace'i **asla değişmez** |
| TD9 | Eşzamanlı güncelleme korunur: istemci güncellemede elindeki `version`'ı gönderir. Version tutmazsa 409 (arada başkası değiştirmiş) |
| TD10 | Silme, todo'nun tag bağlantılarını ve atamalarını aynı transaction'da kaldırır, sonra todo'yu siler. Tag'ler ve üyelikler silinmez |
| TD11 | Workspace sınırı: todo `id + workspaceId` ile aranır; başka workspace'in todo'su her uçta 404 |
| TD12 | `createdByUserId` todo'yu oluşturan kullanıcıdır, değişmez (M1). MEMBER yalnız kendi oluşturduğu todo'yu silebilir, OWNER her todo'yu (§1, M2); aksi 403 |

### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural | Geçerli | Geçersiz |
|---|---|---|:-:|---|---|---|
| `id` | Kimlik | UUID | ✓ | v7 | | |
| `workspaceId` | Workspace | UUID | ✓ | project'in workspace'i; değişmez (TD8) | | |
| `project` | Bağlı project | Project | ✓ | TD7, TD8 | | başka workspace'in project'i |
| `title` | Başlık | metin ≤ 200 | ✓ | TD1 | `Literatür taraması` | `""`, `"   "` |
| `description` | Açıklama | metin ≤ 2000 | | TD2 | | 2001 karakter |
| `status` | Durum | enum `TodoStatus` | ✓ | `TODO`, `IN_PROGRESS`, `DONE`, `CANCELLED`; TD4 | | `done` |
| `priority` | Öncelik | enum `TodoPriority` | ✓ | `LOW`, `MEDIUM`, `HIGH`, `URGENT` | | `CRITICAL` |
| `dueAt` | Bitiş tarihi | Instant | | TD6 | `2026-11-20T09:00:00Z` | `2026-11-20` (saatsiz, saat dilimsiz) |
| `completedAt` | Tamamlanma | Instant | | TD5; istemci yazamaz | | |
| `createdByUserId` | Oluşturan | UUID | ✓ (M1'den) | TD12; istemci yazamaz | | |
| `version` | Sürüm | long | ✓ | optimistic locking; 0'dan başlar, JPA artırır; istemci yazamaz | | |
| `createdAt`, `updatedAt` | | Instant | ✓ | auditing | | |

### Kural nerede korunur

| Kural | İstek | Domain | Sorgu | DB |
|---|:-:|:-:|:-:|:-:|
| Başlık boş olamaz, uzunluk (TD1) | ✓ | ✓ kırpma | | ✓ "boşluk dışı en az bir karakter" kısıtı |
| Açıklama uzunluğu (TD2) | ✓ | | | uzunluk |
| Durum / öncelik değerleri | ✓ (enum'a çevrilemezse 400) | | | ✓ izin verilen değerler |
| Geçiş tablosu (TD4) | | ✓ **entity metodu** (`changeStatus`) | | |
| `completedAt` ↔ DONE (TD5) | | ✓ aynı metot | | ✓ "DONE ise dolu, değilse boş" CHECK'i |
| Project zorunlu, aynı workspace'te (TD7) | ✓ zorunlu | ✓ project `id + workspaceId` ile aranır → 404 | ✓ | ✓ composite FK: (project, workspace) çifti project tablosunda olmalı |
| Project aktif (TD7) | | ✓ → 409 | | |
| Eşzamanlı güncelleme (TD9) | | ✓ `@Version` | | ✓ version kolonu |
| Workspace sınırı (TD11) | | | ✓ `id + workspaceId` | ✓ FK |
| Silme yetkisi (TD12) | | ✓ oluşturan ya da OWNER → aksi 403 | | |

TD4 ve TD5'in yeri önemli: durum, setter ile değil, kuralı bilen bir metotla değişir. `setStatus(DONE)` yazılabilseydi,
`completedAt`'i unutmak tek satırlık bir hata olurdu. Metot kuralı tek yerde tutar. DB CHECK'i ise metodu bypass eden
(elle SQL, yanlış bir güncelleme sorgusu) her yolu yakalar.

### Güncelleme anlamı (PATCH)

`PATCH /api/workspaces/{wid}/todos/{id}` kısmi güncellemedir (JSON Merge Patch anlamı):

| İstekte alan | Anlamı |
|---|---|
| hiç yok | değişmez |
| değer var | o değere değişir |
| `null` | temizlenir. Yalnız isteğe bağlı alanlarda: `description`, `dueAt`. Zorunlu alana (`title`, `status`, `priority`, `projectId`) `null` → 400 |
| `version` | **zorunlu**; tutmazsa 409 |

"Alan hiç yok" ile "alan `null`" farkı Java'da kendiliğinden görünmez: Jackson ikisini de `null` alana çevirir. Bu farkı
yakalamak W4'ün konusudur (seçenekler W4'ün planında).

### Listeleme ve filtreleme (J6, W3, M3)

`GET /api/workspaces/{wid}/todos` yalnız o workspace'in todo'larını döner (M1'den itibaren: yalnız üyeye).

| Parametre | Anlamı | Kural |
|---|---|---|
| `page` | Sayfa (0'dan) | ≥ 0 |
| `size` | Sayfa boyutu | varsayılan 20, en fazla 100 (fazlası 100'e indirilir) |
| `sort` | Sıralama | `createdAt`, `dueAt`, `priority`, `title`; yön `asc` / `desc`; varsayılan `createdAt,desc`. Listede olmayan alan → 400 |
| `status` | Durum filtresi | birden çok verilebilir (`status=TODO&status=IN_PROGRESS`) |
| `priority` | Öncelik filtresi | birden çok verilebilir |
| `projectId` | Project filtresi | bu workspace'te olmayan project → boş liste (hata değil) |
| `tagId` | Tag filtresi | todo'da bu tag takılı olmalı |
| `assigneeId` | Atanan filtresi (M3) | todo bu kullanıcıya atanmış olmalı; `me` değeri isteği yapanı anlatır |
| `dueBefore`, `dueAfter` | Bitiş aralığı | `dueAt` olmayan todo'lar bu filtrelerde dışarıda kalır |
| `q` | Metin arama | başlık **veya** açıklamada, büyük / küçük harf duyarsız, "içerir" |

- Filtreler birbirine **VE** ile bağlanır. Aynı filtrenin birden çok değeri **VEYA**'dır.
- `priority` sıralaması alfabetik değil, anlamına göredir: `LOW < MEDIUM < HIGH < URGENT`. Enum metin olarak saklandığı
  için DB alfabetik sıralar; bunun çözümü J6'da konuşulur.
- Sayfadaki her todo; project adı, tag'leri ve atananlarıyla birlikte döner. Sorgu sayısı sayfa boyutundan **bağımsız**
  olmalıdır: N+1 yok (J6'da ölçülür, M3'te atananlarla yeniden kontrol edilir).

### İlişkiler

| İlişki | Tip | Neden |
|---|---|---|
| Todo → Workspace | `workspaceId` (UUID), navigasyon yok | Yalnız sorgu filtresi ve composite FK'lerin ortak kolonu |
| Todo → Project | `@ManyToOne`, LAZY, zorunlu | Cevapta project'in adı gösterilir. Projenin `@ManyToOne` örneği |
| Todo → oluşturan | `createdByUserId` (UUID), navigasyon yok | Yalnız yetki kontrolü ve gösterim |
| Todo → Tag'ler | `TodoTag` üzerinden; detay §7 | Join kaydının kendi verisi ve kuralları var |
| Todo → atananlar | `TodoAssignee` üzerinden; detay §8 | Aynı sebep; ayrıca üyeliğe FK ile bağlı |

### Kararlar

- **Project zorunlu.** Workspace → Project → Todo hiyerarşisi katıdır; "project'siz todo" ikinci bir liste ve ikinci bir
  kural seti (workspace düzeyinde todo) getirirdi. Bedeli: hızlıca bir not düşmek isteyen kullanıcı önce bir project
  seçmek zorunda. İstemci bunu bir "Genel" project'iyle çözebilir; sunucu otomatik project açmaz.
- **`workspaceId` todo'da da tutulur.** Workspace project'ten türetilebilir, yani bu bir tekrar. Ama tekrar bilinçli:
  - etiketleme ve atamanın "aynı workspace" kuralı, todo'nun workspace'ini kendi satırında taşımasını gerektirir
    (composite FK'ler bu kolonu kullanır);
  - workspace'in bütün todo'larını listelemek project'e join gerektirmez.
  Tekrarın tutarsızlaşmaması da DB'de korunur: todo, project'e `(project, workspace)` çiftiyle bağlanır. Yanlış workspace
  yazılamaz.
- **Hard delete.** Todo'ya bağlı kayıtlar (etiketleme, atama) onunla birlikte açıkça silinir; denetim izi gereksinimi yok.
  "Vazgeçilmiş iş" anlamı için zaten `CANCELLED` var.
- **`@Version` yalnız todo'da.** Ekipte gerçekten eşzamanlı güncellenen kayıt bu: iki üye aynı todo'yu düzenler. Project ve
  tag adı için "son yazan kazanır" kabul edilebilir.
- **Version'ı istemci gönderir.** `@Version` tek başına yalnız aynı transaction içindeki yarışı yakalar. "Ben okuduktan
  sonra başkası değiştirdi mi?" sorusu, istemcinin okuduğu version'ı geri göndermesiyle cevaplanır.
- **Durum geçiş tablosu.** Serbest geçişe izin vermek daha basit olurdu. Tablo, iş kuralının domain nesnesinde nasıl
  durduğunu öğretmek için seçildi (ve gerçek ürünlerde de genellikle böyledir).
- **Durum değişikliği her üyeye açık.** "Yalnız atanan kişi DONE yapabilir" gibi bir kural ekibin esnekliğini azaltır ve
  yetki tablosunu büyütür. v1'de her üye her todo'nun durumunu değiştirebilir; silme ise geri alınamaz olduğu için
  oluşturana ve OWNER'a sınırlıdır.

---

## 7. Tag ve etiketleme (TodoTag)

> Adımlar: **J5**, **J6** (filtre ve yükleme), **W3** (REST), **M1** (üyeliğe göre erişim), **M2** (silmenin OWNER'a özel olması).
> Genel kurallar: §1.

### Tag

#### Nedir

Workspace düzeyinde, todo'lara takılan serbest etiket: "acil", "okul", "beklemede". Project'ten farkı: bir todo'nun
**birden çok** tag'i olabilir, tag bir klasör değil bir işarettir. Tag workspace'in bütün project'lerinde kullanılabilir.

#### Yaşam döngüsü

Oluşturulur, adı ya da rengi değişebilir, **gerçekten silinir**. Silinince bağlantıları da gider, todo'lar kalır.

#### Kurallar

| # | Kural |
|---|---|
| TG1 | Ad kırpılır; kırpıldıktan sonra 1–50 karakterdir |
| TG2 | Aynı workspace'te iki tag aynı adı taşıyamaz; büyük / küçük harf duyarsız |
| TG3 | Renk isteğe bağlıdır. Verilirse `#` + 6 onaltılık rakamdır (`#E11D48`). Büyük harfe çevrilerek saklanır (`#e11d48` → `#E11D48`) |
| TG4 | Tag silinince bütün todo bağlantıları aynı transaction'da kaldırılır, sonra tag silinir. Todo'lar etkilenmez |
| TG5 | Listeleme ada göre sıralı, sayfasız (bir workspace'in tag sayısı küçük kabul edilir) |
| TG6 | Oluşturma ve düzenleme her üyeye açık; silme yalnız OWNER'ın işidir, MEMBER → 403 (M2) |
| TG7 | Workspace sınırı: başka workspace'in tag'i her uçta 404 |

#### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural | Geçerli | Geçersiz |
|---|---|---|:-:|---|---|---|
| `id` | Kimlik | UUID | ✓ | v7 | | |
| `workspaceId` | Workspace | UUID | ✓ | değişmez | | |
| `name` | Ad | metin ≤ 50 | ✓ | TG1, TG2 | `acil` | `""`; `acil` varken `ACİL` |
| `color` | Renk | metin = 7 | | TG3 | `#E11D48` | `red`, `#E11`, `E11D48` |
| `createdAt`, `updatedAt` | | Instant | ✓ | auditing | | |

#### Kural nerede korunur

| Kural | İstek | Domain | DB |
|---|:-:|:-:|:-:|
| Ad boş olamaz, uzunluk (TG1) | ✓ | ✓ kırpma | ✓ "boşluk dışı en az bir karakter" kısıtı |
| Ad tekil (TG2) | | ✓ ön kontrol → 409 | ✓ "workspace + küçük harfe çevrilmiş ad" tekilliği |
| Renk biçimi (TG3) | ✓ regex | ✓ büyük harf | ✓ biçim kısıtı |
| Silmede bağlantılar (TG4) | | ✓ tek transaction | ✓ FK, bağlantı varken tag silinemez (sessiz cascade yok) |
| Silme OWNER'da (TG6) | | ✓ `requireOwner` → 403 | |

### Etiketleme (TodoTag)

#### Nedir

"Şu tag şu todo'ya takılı" kaydı. Todo ile Tag arasındaki çoka-çok ilişkinin kendisi.

#### Kurallar

| # | Kural |
|---|---|
| TT1 | Todo ve tag **aynı workspace'e** ait olmalıdır. Başka workspace'in todo'su ya da tag'i 404 |
| TT2 | Aynı tag aynı todo'ya bir kez takılır. Takılı tag'i yeniden takmak hata değildir (204, ikinci kayıt oluşmaz) |
| TT3 | Takılı olmayan tag'i çıkarmak hata değildir (204). Ama todo ya da tag yoksa / başka workspace'inse 404 |
| TT4 | Bağlantının kaldırılması todo'yu da tag'i de silmez |
| TT5 | Takılma zamanı (`addedAt`) tutulur |

TT2 ve TT3 **idempotent**'tir: aynı istek kaç kez gelirse gelsin sonuç aynıdır. Bu yüzden ekleme `PUT` (bir kaynağı
"olsun" diye koyar), çıkarma `DELETE`'tir (§9).

#### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural |
|---|---|---|:-:|---|
| `id` | Kimlik | UUID | ✓ | v7 |
| `workspaceId` | Workspace | UUID | ✓ | todo'nun ve tag'in workspace'iyle aynı (TT1) |
| `todo` | Todo | Todo | ✓ | `@ManyToOne`, LAZY |
| `tag` | Tag | Tag | ✓ | `@ManyToOne`, LAZY |
| `addedAt` | Takılma zamanı | Instant | ✓ | TT5 |

`createdAt` / `updatedAt` yok. Bağlantı değişmez, ya vardır ya yoktur. `addedAt` "oluşturma zamanı"nın domain'deki adı.

#### Kural nerede korunur

| Kural | Domain | Sorgu | DB |
|---|:-:|:-:|:-:|
| Aynı workspace (TT1) | ✓ todo ve tag `id + workspaceId` ile aranır → 404 | ✓ | ✓ iki composite FK: (todo, workspace) ve (tag, workspace) çiftleri |
| Tek bağlantı (TT2) | ✓ var mı kontrolü → değişiklik yok | | ✓ (todo, tag) tekilliği (yarış) |

TT2'deki yarış: aynı anda iki "tak" isteği "yok" görüp ikisi de eklemeye çalışırsa, DB tekilliği ikincisini reddeder.
İdempotent bir uçta bu hata kullanıcıya 409 olarak değil, başarı (204) olarak dönmelidir: sonuçta tag takılıdır.

#### İlişkiler ve navigasyon

```text
Todo  1 ──── N  TodoTag  N ──── 1  Tag
```

- TodoTag → Todo ve TodoTag → Tag: `@ManyToOne`, LAZY. İlişkinin sahibi (FK'ler) TodoTag'dedir.
- Todo → TodoTag koleksiyonu (`@OneToMany(mappedBy)`): todo cevabında tag'ler gösterildiği için **gerekebilir**. Tutup
  tutmamak J5'in karar noktasıdır (planda önerilir, Onat onaylar). Tutulursa nasıl yükleneceği (N+1) J6'nın konusudur.
- Tag → TodoTag koleksiyonu: tutulmaz. "Bu tag hangi todo'larda" sorusu todo listesinin `tagId` filtresinin işi.

### Kararlar

- **`@ManyToMany` değil, açık entity.** `@ManyToMany`'de join tablosu görünmezdir: `addedAt` ve workspace kolonu
  eklenemez, bağlantının yaşam döngüsü (idempotent ekleme, silmede temizlik) kontrol edilemez, Hibernate koleksiyon
  değişikliğinde bütün satırları silip yeniden ekleyebilir. Açık entity'de her şey görünür.
- **Sessiz cascade yok.** DB'de "tag silinince bağlantıları da sil" kuralı tanımlanabilirdi. Seçilmedi: silme, service'te
  açıkça ve aynı transaction'da yapılır. Biri bunu unutursa FK hatası alır, veri sessizce kaybolmaz.
- **Bağlantıda workspace kolonu.** Workspace, todo'dan da tag'den de bulunabilir; tekrar ediyor gibi görünür. Ama "iki taraf
  aynı workspace'te" kuralını DB'de kurmanın tek yolu, iki composite FK'nin aynı workspace kolonunu paylaşmasıdır.
- **Tag silinir, project arşivlenir.** Tag hafif bir işarettir; silinmesi todo'lardan bir etiketi kaldırır, başka bir şey
  kaybolmaz. Project ise todo'ların bağlamıdır (§5). Silme bütün ekibin todo'larını etkilediği için OWNER'dadır.

---

## 8. Atama (TodoAssignee)

> Adım: **M3**. Üyelik kuralları: §4. Genel kurallar: §1.

### Nedir

"Şu todo şu üyeye atanmış" kaydı. Bir todo'nun birden çok atananı olabilir, hiç olmayabilir. Atanan kişi, todo'nun
workspace'inin **üyesi** olmalıdır.

### Yaşam döngüsü

Eklenir ve gerçekten silinir. Atama değişmez, ya vardır ya yoktur. Üç yoldan kalkar: biri atamayı kaldırır, todo silinir
(TD10) ya da atanan kişi workspace'ten çıkar (WM6) / hesabını kapatır (U11).

### Kurallar

| # | Kural |
|---|---|
| AS1 | Atanan kullanıcı todo'nun workspace'inin üyesi olmalıdır. Todo başka workspace'inse 404; kullanıcı bu workspace'in üyesi değilse 404 |
| AS2 | Aynı kullanıcı aynı todo'ya bir kez atanır. Atanmış kişiyi yeniden atamak hata değildir (204, ikinci kayıt oluşmaz) |
| AS3 | Atanmamış kişinin atamasını kaldırmak hata değildir (204). Ama todo yoksa / başka workspace'inse 404 |
| AS4 | Üye çıkarılınca ya da ayrılınca o workspace'teki atamaları aynı transaction'da kalkar (WM6). Todo'lar kalır |
| AS5 | Atama ve kaldırma her üyeye açık; kişi kendini de atayabilir |
| AS6 | Atanma zamanı (`assignedAt`) tutulur |
| AS7 | Arşivlenmiş workspace'te atama değişmez (§1) |

AS2 ve AS3 etiketlemedeki gibi **idempotent**'tir: ekleme `PUT`, kaldırma `DELETE`.

### Alanlar

| Alan | Anlamı | Tip | Zorunlu | Kural |
|---|---|---|:-:|---|
| `id` | Kimlik | UUID | ✓ | v7 |
| `workspaceId` | Workspace | UUID | ✓ | todo'nun workspace'iyle aynı |
| `todo` | Todo | Todo | ✓ | `@ManyToOne`, LAZY |
| `userId` | Atanan | UUID | ✓ | bu workspace'in üyesi (AS1) |
| `assignedAt` | Atanma zamanı | Instant | ✓ | AS6 |

### Kural nerede korunur

| Kural | Domain | Sorgu | DB |
|---|:-:|:-:|:-:|
| Todo aynı workspace'te (AS1) | ✓ todo `id + workspaceId` ile aranır → 404 | ✓ | ✓ composite FK: (todo, workspace) çifti todo tablosunda |
| Atanan üye (AS1) | ✓ üyelik `workspaceId + userId` ile aranır → 404 | ✓ | ✓ composite FK: (workspace, kullanıcı) çifti **üyelik** tablosunda olmalı |
| Tek atama (AS2) | ✓ var mı kontrolü → değişiklik yok | | ✓ (todo, kullanıcı) tekilliği (yarış → 204) |
| Çıkarılınca atamalar (AS4) | ✓ tek transaction | | ✓ FK: atama varken üyelik silinemez |

### İlişkiler

```text
WorkspaceMember (workspace, kullanıcı) 1 ──── N  TodoAssignee  N ──── 1  Todo
```

- TodoAssignee → Todo: `@ManyToOne`, LAZY. TodoAssignee → kullanıcı: `userId` (UUID); cevapta görünen ad gerektiği için
  yükleme sorgusu kullanıcıyla birleşir.
- Todo → TodoAssignee koleksiyonu: tag'lerle aynı karar (J5'te verilen karar burada da uygulanır), N+1 M3'te ölçülür.

### Kararlar

- **FK kullanıcıya değil üyeliğe.** Atama yalnız `users`'a bağlansaydı DB, "atanan kişi bu workspace'in üyesi" kuralını
  bilmezdi; üyelikten çıkarılan biri atanmış kalabilirdi. `(workspace, kullanıcı)` çiftiyle üyelik tablosuna bağlanmak
  kuralı DB'ye taşır ve üyelik silinirken atamaların unutulmasını FK hatasıyla yakalar.
- **Çoklu atama.** Tek atanan (`assigneeId` kolonu) daha basit olurdu ama ekip işlerinde bir todo'yu iki kişinin üstlenmesi
  sık görülür. Açık entity, etiketlemeyle aynı kalıbı tekrar eder; yeni bir şey öğretmesi FK'nin üyeliğe gitmesidir.
- **Atamayı herkes yapabilir.** "Yalnız OWNER atar" ekipte darboğaz olur. Atama geri alınabilir bir işlemdir; yetki tablosunu
  büyütmeye değmez.

---

## 9. API ve hata sözleşmesi

> Hata sözleşmesi **W2**'de kurulur; uçlar ilgili adımlarda eklenir. Kurallar entity bölümlerinde, burada yalnız şekiller.

### Genel

- Kök yol `/api`. İstek ve cevap gövdeleri JSON, alan adları camelCase.
- Workspace içindeki her kaynak workspace'in altındadır: `/api/workspaces/{wid}/…`. Path'teki `wid`, isteğin sınırıdır;
  kayıt bu workspace'te değilse 404.
- Zamanlar ISO-8601 UTC: `"2026-11-12T10:15:30Z"`. Saatsiz ya da saat dilimsiz tarih kabul edilmez (400).
- Id'ler UUID metni. Path'teki id UUID değilse 400.
- Oluşturma uçları 201 ve `Location: /api/…/<id>` döner, gövdede oluşturulan kayıt durur.
- `/actuator/health` dışındaki her uç `Authorization: Bearer <access token>` ister (S1'den itibaren). Token'ı Keycloak
  verir; API'de register, login, refresh ya da logout ucu yoktur (§3).
- Cevapta entity yoktur; her cevap bir DTO'dur (record).

### Uçlar

#### Kullanıcı (§2, §3)

| Uç | İstek gövdesi | Başarı | Hatalar |
|---|---|---|---|
| `GET /api/users/me` | — | 200 `User` (ilk istekse kayıt bu istekte açılır, §2 U2) | 401 |
| `DELETE /api/users/me` | — | 204 | 401; 409 son OWNER (U10) |

Kayıt, giriş, token yenileme ve çıkış Keycloak'ın uçlarıdır (OIDC discovery:
`<issuer>/.well-known/openid-configuration`); API'nin sözleşmesine girmez.

Bütün yazma uçları (POST, PUT, PATCH, DELETE) R1'den itibaren 429 + `Retry-After` dönebilir (§13).

#### Workspace ve üyeler (§4)

| Uç | İstek | Başarı | Hatalar |
|---|---|---|---|
| `POST /api/workspaces` | `name` | 201 `Workspace` | 400 |
| `GET /api/workspaces` | `?status=ACTIVE\|ARCHIVED` (varsayılan ACTIVE) | 200 `Workspace[]` | |
| `GET /api/workspaces/{wid}` | — | 200 `Workspace` | 404 |
| `PATCH /api/workspaces/{wid}` | `name?` | 200 `Workspace` | 400, 403, 404, 409 arşivli |
| `POST /api/workspaces/{wid}/archive` | — | 204 | 403, 404 |
| `GET /api/workspaces/{wid}/members` | — | 200 `Member[]` | 404 |
| `POST /api/workspaces/{wid}/members` | `email`, `role?` | 201 `Member` | 400, 403, 404 workspace ya da kullanıcı, 409 zaten üye / arşivli |
| `PATCH /api/workspaces/{wid}/members/{userId}` | `role` | 200 `Member` | 400, 403, 404, 409 son OWNER / arşivli |
| `DELETE /api/workspaces/{wid}/members/{userId}` | — | 204 (kendi `userId`'si ise ayrılma) | 403 başkasını çıkaran MEMBER, 404, 409 son OWNER |
| `GET /api/workspaces/{wid}/activity` | `?page, size` | 200 `Page<Activity>` (yeniden eskiye) | 404 (K2, §14) |

#### Project (§5)

| Uç | İstek | Başarı | Hatalar |
|---|---|---|---|
| `POST /api/workspaces/{wid}/projects` | `name`, `description?` | 201 `Project` | 400, 404, 409 ad / arşivli workspace |
| `GET /api/workspaces/{wid}/projects` | `?status=ACTIVE\|ARCHIVED` (varsayılan ACTIVE) | 200 `Project[]` | 404 |
| `GET /api/workspaces/{wid}/projects/{id}` | — | 200 `Project` | 404 |
| `PATCH /api/workspaces/{wid}/projects/{id}` | `name?`, `description?` | 200 `Project` | 400, 404, 409 ad / arşivli |
| `POST /api/workspaces/{wid}/projects/{id}/archive` | — | 204 | 403, 404, 409 arşivli workspace |

#### Todo (§6, §7, §8)

| Uç | İstek | Başarı | Hatalar |
|---|---|---|---|
| `POST /api/workspaces/{wid}/todos` | `projectId`, `title`, `description?`, `priority?`, `dueAt?` | 201 `Todo` | 400; 404 workspace / project; 409 arşivli project / workspace |
| `GET /api/workspaces/{wid}/todos` | query: §6 "Listeleme ve filtreleme" | 200 `Page<Todo>` | 400 geçersiz sort / parametre; 404 |
| `GET /api/workspaces/{wid}/todos/{id}` | — | 200 `Todo` | 404 |
| `PATCH /api/workspaces/{wid}/todos/{id}` | `version` + değişen alanlar (`title`, `description`, `status`, `priority`, `dueAt`, `projectId`) | 200 `Todo` | 400; 404; 409 geçersiz geçiş / version / arşivli project |
| `DELETE /api/workspaces/{wid}/todos/{id}` | — | 204 | 403 başkasının todo'sunu silen MEMBER; 404 |
| `PUT /api/workspaces/{wid}/todos/{id}/tags/{tagId}` | — | 204 | 404 todo ya da tag; 409 arşivli |
| `DELETE /api/workspaces/{wid}/todos/{id}/tags/{tagId}` | — | 204 | 404 todo ya da tag; 409 arşivli |
| `PUT /api/workspaces/{wid}/todos/{id}/assignees/{userId}` | — | 204 | 404 todo ya da üye; 409 arşivli |
| `DELETE /api/workspaces/{wid}/todos/{id}/assignees/{userId}` | — | 204 | 404 todo; 409 arşivli |

#### Tag (§7)

| Uç | İstek | Başarı | Hatalar |
|---|---|---|---|
| `POST /api/workspaces/{wid}/tags` | `name`, `color?` | 201 `Tag` | 400, 404, 409 ad / arşivli |
| `GET /api/workspaces/{wid}/tags` | — | 200 `Tag[]` | 404 |
| `PATCH /api/workspaces/{wid}/tags/{id}` | `name?`, `color?` | 200 `Tag` | 400, 404, 409 ad / arşivli |
| `DELETE /api/workspaces/{wid}/tags/{id}` | — | 204 | 403, 404, 409 arşivli |

### Cevap şekilleri

```text
User       { id, email, displayName, createdAt }
Workspace  { id, name, status, myRole, createdAt, updatedAt }        ← myRole M1'den itibaren
Member     { userId, email, displayName, role, joinedAt }
Project    { id, name, description, status, createdAt, updatedAt }
Todo       { id, title, description, status, priority, dueAt, completedAt,
             project: { id, name },
             tags: [ { id, name, color } ],                        ← ada göre sıralı
             assignees: [ { userId, displayName } ],               ← görünen ada göre sıralı (M3)
             createdBy: { userId, displayName },                   ← M1'den itibaren
             version, createdAt, updatedAt }
Tag        { id, name, color, createdAt, updatedAt }
Activity   { id, type, actor: { userId, displayName }, subject: { type, id }, data, occurredAt }   ← K2
Page<T>    { content: [T], page, size, totalElements, totalPages }
```

- `User` cevabında `keycloakId` ve `status` yok. `createdBy` ve `assignees`'ta email yok; email yalnız üye listesinde (`Member`) görünür.
- `Page<T>` **kendi DTO'muzdur**. Spring Data'nın `Page` nesnesini doğrudan JSON'a yazmak, iç yapısını (sort,
  pageable alanları) API sözleşmesi yapar; Spring Data bunun için uyarı da loglar.
- Değeri olmayan isteğe bağlı alanlar `null` olarak yazılır (alan atlanmaz). İstemci her zaman aynı şekli görür.
- Hesabını kapatmış bir kullanıcının oluşturduğu todo'larda `createdBy` yine görünür (kullanıcı silinmez).

### Hata sözleşmesi (W2, S1)

Her hata `application/problem+json` ve `ProblemDetail` şeklindedir:

```json
{
  "type": "about:blank",
  "title": "Conflict",
  "status": 409,
  "detail": "A project named 'Literatür' already exists in this workspace",
  "instance": "/api/workspaces/0193…/projects"
}
```

Validation hatalarında ayrıca hangi alanın neden hatalı olduğu:

```json
{
  "title": "Bad Request",
  "status": 400,
  "detail": "Validation failed",
  "instance": "/api/workspaces/0193…/todos",
  "errors": [
    { "field": "title", "message": "must not be blank" },
    { "field": "dueAt", "message": "must be an ISO-8601 instant" }
  ]
}
```

| Durum | Status | Kim üretir |
|---|---|---|
| Validation, bozuk JSON, geçersiz parametre / UUID / enum | 400 | MVC + `@RestControllerAdvice` |
| Token yok / geçersiz / süresi dolmuş, hesap kapalı (U7) | 401 + `WWW-Authenticate: Bearer …` | Security filter zinciri |
| Üye ama rolü yetmiyor (MEMBER, OWNER işi) | 403 | `@RestControllerAdvice` (domain exception) |
| Kayıt yok, başka workspace'in, ya da workspace'in üyesi değil | 404 | `@RestControllerAdvice` (domain exception) |
| Yanlış method (`PUT /api/users/me`) | 405 | MVC |
| Tekillik, geçersiz geçiş, arşivli kayıt, version çakışması, son OWNER | 409 | `@RestControllerAdvice` |
| İstek sınırı aşıldı (R1) | 429 + `Retry-After` | rate limit filter'ı ya da interceptor'ı (§13) |
| Beklenmeyen hata | 500, `detail` genel bir cümle | `@RestControllerAdvice` |

Kurallar:
- **Domain exception'ları HTTP bilmez.** Service `ResourceNotFoundException` ya da `AccessDeniedException` benzeri bir domain
  exception'ı fırlatır, status'a çeviren advice'tır. Service bir gün HTTP olmayan bir yerden (bir consumer, bir job)
  çağrılırsa aynı exception anlamlı kalır.
- **Rol 403'ü ile filter zincirinin 403'ü farklı yerlerden gelir.** Filter zinciri yalnız "kimliği doğrulanmış mı?"
  sorusunu cevaplar (401). Workspace rolü service'te kontrol edilir; 403'ü domain exception'ından advice üretir.
- 500'de stack trace, SQL ya da sınıf adı **dışarı sızmaz**; ayrıntı yalnız log'dadır.
- DB tekillik ihlali (yarış) 409'a çevrilirken constraint adına bakılır. Her `DataIntegrityViolationException` 409 değildir;
  tanınmayan bir ihlal 500'dür. İdempotent uçlarda (etiketleme, atama) tekillik yarışı 204'tür.
- Filter zincirindeki hatalar (401) MVC'ye ulaşmadan oluşur. `@RestControllerAdvice` onları göremez; Security'nin kendi
  handler'ı aynı `ProblemDetail` şeklini üretir (S1).

---

## 10. Kalite: test, loglama, performans, bitti tanımı

> Adımlar: **J1** (PostgreSQL Testcontainers altyapısı), **Q1–Q3**. Kurallar her adımda geçerli; persistence testleri
> her J adımında, Keycloak, Redis ve Kafka testlerinin çoğu Q1'de yazılır. Canlı ortam §11'de, frontend §12'de,
> Redis §13'te, Kafka §14'te.

### Test

Testler gerçek PostgreSQL'e karşı çalışır (Testcontainers). H2 kullanılmaz: CHECK'ler, ifade üzerindeki tekillik,
composite FK'ler ve satır kilitleri gerçek DB'de test edilmeden doğrulanmış sayılmaz. Redis ve Kafka da aynı sebeple
Testcontainers'la gerçektir; sahte (mock) broker ya da gömülü Redis kullanılmaz. Kafka üzerinden gelen sonuçlar (aktivite
akışı) eventual consistent olduğu için Awaitility ile beklenerek doğrulanır, `sleep` ile değil.

Kimlik için iki seviye:
- Testlerin çoğu Keycloak'sız çalışır: Spring Security Test'in `jwt()`'si istenen `sub` ve claim'lerle doğrulanmış bir
  token yerine geçer. Workspace, rol ve domain testleri bunu kullanır.
- Token doğrulamanın kendisi (imza, `iss`, `aud`, `exp`) ve uçtan uca akış, Testcontainers'la açılan gerçek bir Keycloak'a
  karşı, aynı realm dosyasıyla test edilir.

| Alan | Senaryo | Beklenen |
|---|---|---|
| Token doğrulama (Keycloak) | gerçek Keycloak'tan alınmış token ile `/me` | 200 |
| Token doğrulama (Keycloak) | süresi dolmuş, `aud`'u yanlış, başka realm'in, ID token, imzası bozulmuş | hepsi 401 |
| İlk istekte kullanıcı | yeni bir `sub` ile `/me` | 200; kullanıcı tablosunda bir satır, email ve ad token'dan |
| İlk istekte kullanıcı | token'daki email değişmiş | sonraki istekte kopya güncel |
| Eşzamanlılık | aynı yeni `sub` ile 10 paralel ilk istek | 10 × 200; kullanıcı tablosunda tek satır |
| Hesap kapatma | `DELETE /me` → aynı token'la `/me` | 204, sonra 401; Keycloak'ta kullanıcı devre dışı |
| Workspace sınırı | Zeynep (üye değil), Ayşe'nin workspace'ine ve içindeki project / todo / tag'e GET, PATCH, DELETE | hepsi 404, veri değişmemiş |
| Workspace sınırı | Ayşe, A workspace'inin todo'sunu B workspace'inin project'ine taşımaya çalışır (iki workspace'in de üyesi) | 404 |
| Rol | Mehmet (MEMBER) project arşivler, tag siler, üye ekler, Ayşe'nin todo'sunu siler | hepsi 403; kendi todo'sunu silmek 204 |
| Son OWNER | tek OWNER ayrılmaya ya da rolünü düşürmeye çalışır | 409 |
| Son OWNER, eşzamanlılık | iki OWNER aynı anda birbirinin rolünü düşürür | biri 200, diğeri 409; workspace'te en az bir OWNER |
| Üye çıkarma | atanmış bir üye çıkarılır | atamaları kalkmış, todo'lar duruyor |
| Hesap kapatma | başka üyeli bir workspace'in son OWNER'ı hesabını kapatır | 409; başka OWNER atadıktan sonra 204 ve üyelikleri kalkmış |
| Arşiv | arşivlenmiş workspace'te todo oluşturma, tag takma, üye ekleme | hepsi 409; üyenin ayrılması 204 |
| DB | `completedAt` dolu ama durum DONE değil (doğrudan SQL ile) | DB reddeder |
| DB | başka workspace'in project'i ile todo (doğrudan SQL ile) | DB reddeder (composite FK) |
| DB | üye olmayan kullanıcıya atama (doğrudan SQL ile) | DB reddeder (üyeliğe composite FK) |
| DB | aynı workspace'te "Tez" ve "tez" project'i | DB reddeder |
| Optimistic locking | aynı version ile iki PATCH | ikincisi 409 |
| Durum makinesi | `CANCELLED → DONE` | 409; `DONE → TODO` sonrası `completedAt` null |
| N+1 | 20 todo × 3 tag × 2 atananlık sayfa | sorgu sayısı sayfa boyutundan bağımsız (sabit, en fazla 4) |
| Rate limit | aynı kullanıcı eşik aşılana kadar yazma isteği atar | eşikten sonra 429 + `Retry-After`; okuma istekleri etkilenmez; başka kullanıcı etkilenmez |
| Rate limit | Redis kapalıyken yazma isteği | istek çalışır (fail-open), WARN log |
| Üyelik cache'i | Mehmet'in üyeliği cache'te; Ayşe onu çıkarır | Mehmet'in hemen sonraki isteği 404 (bayat cache'ten 200 değil) |
| Üyelik cache'i | Mehmet'in rolü OWNER'dan MEMBER'a düşer | hemen sonraki OWNER işlemi 403 |
| Üyelik cache'i | Redis kapalıyken üyelik kontrolü | doğru karar DB'den verilir |
| Outbox | todo oluşturma transaction'ı rollback olur | `outbox_events`'te satır yok, Kafka'da olay yok |
| Outbox | relay olayı gönderip `published_at` yazmadan durur, yeniden başlar | olay ikinci kez gider; aktivite akışında tek kayıt |
| Consumer | çözümlenemeyen (bozuk) mesaj | DLT'ye gider; sonraki olaylar işlenmeye devam eder |
| Aktivite akışı | Zeynep (üye değil) `/activity` ister | 404 |

Unit test yalnız gerçek mantık içeren yerlerde yazılır (durum makinesi, profil eşitleme, yetki kontrolleri). Spring'in
kendisini test eden test (ör. "repository save edince kaydediyor mu") yazılmaz.

### Loglama

- **Asla loglanmaz:** access token, refresh token, client secret, Keycloak admin parolası, `Authorization` ve `Cookie`
  header'ları.
- Token reddinin sebebi (süresi dolmuş, `aud` yanlış, imza) DEBUG seviyesinde; token'ın kendisi değil, yalnız sebep.
- İlk istekte kullanıcı açılması INFO (uygulamanın id'si ve `sub`); kapalı hesabın reddedilen isteği INFO.
- Keycloak Admin API çağrısının başarısızlığı ERROR (kullanıcı id'si ve HTTP status'u).
- Rol yüzünden reddedilen istekler (403) INFO seviyesinde: kullanıcı id'si, workspace id'si, işlem.
- Rate limit aşımı (429) INFO seviyesinde: kullanıcı id'si ve uç.
- Redis'e, Kafka'ya ya da Keycloak'ın JWKS ucuna ulaşılamaması WARN; DLT'ye düşen her mesaj ERROR (olay id'si ve tipiyle).
- Beklenmeyen 500'ler ERROR seviyesinde, stack trace ile.
- SQL loglaması yalnız local profilde ve gerektiğinde açılır.

### Performans

- Todo listesi tek sayfa için sabit sayıda sorgu çalıştırır. Tag'ler, atananlar ve project adı için todo başına ayrı sorgu
  (N+1) yok.
- Üyelik kontrolü R2'ye kadar her istekte tek bir indexli sorgudur (workspace + kullanıcı tekilliği bunu zaten sağlar).
  R2'den itibaren cache isabetinde DB'ye hiç gidilmez; isabet oranı ve sorgu sayısı R2'de ölçülür.
- Sayfa boyutu en fazla 100.
- Liste sorgusunun en sık kullanılan yolu (workspace + sıralama) index'le desteklenir. Hangi index'in gerektiğine
  `EXPLAIN ANALYZE` çıktısıyla karar verilir, tahminle değil (J6).
- Hikari bağlantı havuzu varsayılan boyutta kalır; ölçmeden değiştirilmez.

### Konfigürasyon

| Ayar | Local | Production |
|---|---|---|
| DB bağlantısı ve parolası | `compose.yaml` varsayılanları (atılabilir local parola, gizli değil: DB yalnız 127.0.0.1'e açık, gerçek veri yok) | `SPRING_DATASOURCE_*` ortam değişkenleri |
| Keycloak issuer | `http://localhost:8180/realms/deeptodo` | `https://<domain>/auth/realms/deeptodo` |
| Token audience | `deeptodo-api` | `deeptodo-api` |
| `deeptodo-api-admin` client secret'ı | `secrets/` dosyası | ortam değişkeni |
| Keycloak admin parolası | `secrets/` dosyası | ortam değişkeni |
| Realm | `realm-deeptodo.json` (`deeptodo-dev-cli` dahil) | aynı dosyanın production hali (`deeptodo-dev-cli` yok, redirect URI'ler public adres) |
| Actuator | health + gözlem endpoint'leri (local profili) | yalnız health |
| CORS (API) | kapalı (Vite dev server `/api`'yi proxy'ler) | kapalı (frontend, API ve Keycloak aynı origin, §12) |
| Redis | `compose.yaml` varsayılanları | iç ağ adresi ve parolası ortam değişkeninden |
| Kafka | `compose.yaml` varsayılanları (tek broker) | iç ağ adresi ortam değişkeninden |
| Rate limit eşikleri (R1) | config (`@ConfigurationProperties`) | aynı config, gerekirse ortam değişkeniyle |

Hiçbir parola, key ya da token repoya girmez. Tek istisna local DB'nin atılabilir compose parolasıdır (yukarıdaki tablo).

### Bitti tanımı (v1)

1. `docker compose up` app, PostgreSQL, Redis, Kafka ve Keycloak'ı birlikte açar; app health `UP`, realm import edilmiş.
2. OpenAPI arayüzünden bütün uçlar Keycloak'tan alınan Bearer token ile denenebilir (Swagger UI'da OAuth2 + PKCE).
3. Yukarıdaki test tablosunun tamamı yeşil (`./mvnw verify`).
4. README: projeyi çalıştırma, mimari özet, önemli tasarım kararları (bu spec'in "Kararlar" bölümlerinden).
5. Spec ile kod çelişmiyor. Çelişki varsa ya kod ya spec düzeltilmiş.
6. Uygulama Oracle Cloud'daki ücretsiz sunucuda, public bir HTTPS adresinde çalışıyor: health `UP`; **web arayüzünden**
   Keycloak'ta kayıt → giriş → workspace → üye ekleme → todo → çıkış akışı canlıda deneniyor. Production ayarları
   "Konfigürasyon" tablosundaki gibi (secret'lar ortamdan, Actuator'da yalnız health, Keycloak'ın yönetim konsolu dışarı
   kapalı).
7. CI / CD (§11): `develop`'a her push'ta testler (`./mvnw verify`, Testcontainers dahil), frontend build'i ve image build
   çalışır. `main`'e push GitHub Actions ile sunucuya deploy eder ve duman testinden geçer; kırmızı build canlıya çıkmaz,
   başarısız deploy önceki sürüme döner.
8. DB yedeği her gün alınıyor ve bir yedek en az bir kez geri yüklenerek denenmiş (§11 D9).

---

## 11. Canlı ortam: CI, sunucu ve deploy

> Adımlar: **Q4** (CI), **Q5** (sunucu), **Q6** (GitHub Actions ile deploy), **F4** (frontend'in canlıya çıkışı).
> Sunucuya, secret'lara ve `main`'e dokunan her aksiyon o anda Onat'ın onayıyla yapılır (`CLAUDE.md`).

### Mimari

```text
 GitHub ── push ──▶ GitHub Actions
                     ├─ CI (her push):  ./mvnw verify (Testcontainers) · frontend build · image build (linux/arm64)
                     │                  → GHCR'a push: ghcr.io/<hesap>/deeptodo:<commit sha>
                     └─ CD (yalnız main): SSH ile sunucuya bağlan → yeni image'ı çek → compose up → duman testi
                                                                          │
                                                                          ▼
 Oracle Cloud Always Free VM (ARM, Ubuntu) ── Docker Compose
   ├── caddy     :80 / :443   HTTPS (Let's Encrypt); "/" → frontend dosyaları, "/api" ve "/actuator/health" → app,
   │                          "/auth" → keycloak ("/auth/admin" dışarı kapalı)
   ├── app       :8080        yalnız compose'un iç ağında
   ├── keycloak  :8080        yalnız iç ağda; `/auth` altında; kendi DB'si (aynı PostgreSQL'de ayrı database)
   ├── postgres  :5432        yalnız iç ağda; iki database (deeptodo, keycloak); veri volume'de; günlük pg_dump yedeği
   ├── redis     :6379        yalnız iç ağda; parolalı; kalıcı veri tutmaz (§13)
   └── kafka     :9092        yalnız iç ağda; tek broker, KRaft; log'u volume'de (§14)
```

### Kurallar

| # | Kural |
|---|---|
| D1 | `develop`'a her push'ta CI çalışır: backend testleri, frontend build'i, image build. Kırmızı build image push etmez |
| D2 | Deploy yalnız `main`'e push'ta (release, Onat'ın kararı) ve aynı commit'in CI'ı yeşilse çalışır. `develop` canlıya çıkmaz |
| D3 | Image'lar commit SHA'sıyla etiketlenir; `latest`'e güvenilmez. Sunucu hangi SHA'yı çalıştırdığını bilir, geri dönüş bir SHA değişikliğidir |
| D4 | Sunucu CPU'su ARM'dır (Ampere): image `linux/arm64` için build edilir. amd64 image ARM'da açılmaz (`exec format error`) |
| D5 | Deploy sonrası duman testi: `https://<domain>/actuator/health` belirli süre içinde `UP` olmalı. Olmazsa önceki SHA'ya dönülür ve job kırmızı biter |
| D6 | Migration'lar uygulama açılırken Flyway ile çalışır. Geri alınamaz bir migration (kolon silme) iki release'e bölünür: önce kod kolonu kullanmayı bırakır, sonra migration siler. Böylece geri dönüş eski kodu bozuk şemayla açmaz |
| D7 | Dışarı yalnız 22 (SSH, yalnız anahtarla; parolayla giriş kapalı), 80 ve 443 açıktır; hem Oracle'ın ağ kurallarında hem sunucunun kendi firewall'unda. App, Keycloak, PostgreSQL, Redis ve Kafka portları dışarı açılmaz. Keycloak'ın yönetim konsolu (`/auth/admin`) Caddy'de dışarı kapalıdır; yalnız SSH tüneliyle açılır |
| D8 | Production secret'ları (DB parolaları, Keycloak admin parolası, `deeptodo-api-admin` client secret'ı) yalnız sunucudaki, yalnız sahibinin okuyabildiği env / secret dosyalarında durur; repoda ve image'da değil. GitHub'da yalnız deploy için gereken SSH anahtarı ve host bilgisi Actions secret'ı olarak durur. Secret'ları Onat girer |
| D9 | DB her gün `pg_dump` ile yedeklenir, son 7 yedek tutulur. **Keycloak'ın database'i de yedeklenir:** kullanıcı hesapları ve parola hash'leri oradadır; kaybı, bütün kullanıcıların hesabını kaybetmek demektir. Bir yedek en az bir kez geri yüklenerek denenir: denenmemiş yedek yedek sayılmaz. Redis ve Kafka yedeklenmez: Redis'te yalnız türetilmiş veri var, yayınlanmamış olaylar ve aktivite kayıtları PostgreSQL'de (§13, §14) |
| D10 | HTTPS bir domain ister: ücretsiz bir alt alan adı (DuckDNS gibi) ya da Onat'ın kendi domain'i. Seçim Q5'in planında |
| D11 | Container'lar sunucu yeniden başlayınca kendiliğinden açılır (`restart: unless-stopped`); app container'ı non-root çalışır (Q3) |
| D12 | Keycloak production modunda çalışır (`start`, `start-dev` değil): hostname ve proxy ayarları açıkça verilir (`/auth` yolu, Caddy'nin `X-Forwarded-*` header'larına güven), realm dosyası import edilir. Keycloak sürümü sabitlenir; yükseltme ayrı bir iştir |

### Kararlar

- **Oracle Cloud Always Free.** Kalıcı ücretsiz katmandaki ARM VM; app, PostgreSQL, Redis, Kafka, Keycloak ve Caddy'yi
  tek makinede taşır. Kafka ve Keycloak (ikisi de JVM) en çok bellek isteyen servisler; heap'leri sınırlanır, toplam
  bellek Q5'te ölçülür.
  Bedelleri:
  - hesap açarken kart doğrulaması istenir (hesabı Onat açar);
  - bölgede kapasite yoksa VM açılamayabilir;
  - az kullanılan ücretsiz instance'lar için geri alma politikası vardır.

  Güncel limitler ve kurallar Q5'te resmi dokümandan doğrulanır. Alternatif PaaS'lar (Render, Fly.io, Railway) daha az iş
  ister, ama ücretsiz katmanları uyur, sınırlıdır ya da kaldırıldı. Ayrıca sunucu yönetmeyi (SSH, firewall, reverse proxy,
  yedek) öğretmezler.
- **Compose'da PostgreSQL, managed DB değil.** Ücretsiz ve tek makine. Bedeli: yedek ve güncelleme bizim işimiz (D9).
- **Tek Kafka broker.** Replikasyon yok; broker çökerse olaylar outbox'ta bekler ve broker dönünce gönderilir (§14 OB3).
  Tek makinede üç broker güvenilirlik değil, yalnız bellek tüketimi getirirdi.
- **Keycloak aynı domain'de, `/auth` altında.** Ayrı bir alt alan adı (`auth.<domain>`) da olurdu, ama ikinci bir
  sertifika ve arayüzün token ucuna yaptığı çağrı için CORS ayarı gerektirirdi. Aynı origin'de ikisi de gerekmez.
- **Keycloak'ın DB'si aynı PostgreSQL'de, ayrı database.** Ayrı bir PostgreSQL container'ı bellek tüketirdi. Ayrı
  database ve kullanıcı, iki uygulamanın birbirinin tablolarına dokunmamasını sağlar.
- **Caddy, Nginx değil.** Let's Encrypt sertifikasını kendisi alır ve yeniler, config birkaç satırdır. Nginx + certbot aynı
  işi daha çok parçayla yapar.
- **Kubernetes yok.** Tek makine, tek instance; compose yeterli.
- **SSH ile push deploy.** Actions sunucuya SSH ile bağlanır, SHA'yı yazar, `docker compose pull && docker compose up -d`
  çalıştırır. Basit ve görünür. Otomatik image çeken araçlar (Watchtower gibi) neyin ne zaman deploy edildiğini gizler.
- **Image GHCR'da.** GitHub hesabıyla gelir, Actions'tan `GITHUB_TOKEN` ile push edilir; ayrı bir registry hesabı gerekmez.
- **`develop` CI, `main` CD.** Her push canlıya gitmez; release Onat'ın kararıdır.

---

## 12. Frontend

> Adımlar: **F1–F4**. Frontend kodunu Claude yazar, Onat review etmez (`CLAUDE.md` → "Roller"). Öğrenme hedefi değildir;
> backend'in gerçek bir istemciyle kullanılmasını ve canlıda gösterilebilmesini sağlar.

### Nedir

React ile yazılmış tek sayfalık bir web uygulaması (SPA), repoda `frontend/` klasöründe. Backend'in uçlarını kullanır,
kendi iş kuralı yoktur: kuralların hepsi API'dedir (§2–§8). Frontend'deki doğrulamalar yalnız kullanıcıya hızlı geri
bildirim içindir, güvenlik sağlamaz.

### Ekranlar

| Ekran | Ne yapar | Uçlar (§9) |
|---|---|---|
| Giriş / çıkış | "Giriş" ve "Kayıt ol" Keycloak'ın sayfasına yönlendirir; dönüşte oturum kurulur; çıkış Keycloak'ın end-session ucundan | Keycloak (OIDC) |
| Workspace listesi | üye olunan workspace'ler, oluşturma, arşiv görünümü | workspaces |
| Workspace | project listesi, tag yönetimi, üyeler (OWNER için ekle / rol değiştir / çıkar), ayrılma, aktivite akışı | projects, tags, members, activity |
| Todo listesi | filtreler (durum, öncelik, project, tag, atanan, bitiş aralığı, arama), sayfalama, sıralama | todos |
| Todo detayı | düzenleme, durum geçişi, tag takma, atama, silme | todos |
| Hesap | profil (`/me`), parola ve profil değişikliği için Keycloak'ın hesap sayfasına bağlantı, çıkış, hesap kapatma | users |

### Kurallar

| # | Kural |
|---|---|
| FE1 | Token'lar (access, refresh, ID) yalnız bellekte tutulur; `localStorage` ya da `sessionStorage`'a yazılmaz. Sayfa yenilenince oturum, Keycloak'ın kendi oturum cookie'si üzerinden sessizce yeniden kurulur (`prompt=none`) |
| FE2 | Giriş yalnız authorization code + PKCE ile yapılır; parola arayüzde hiç girilmez. OIDC işini bir kütüphane yapar (`oidc-client-ts` ya da `keycloak-js`; seçim F1'de), elle yazılmaz |
| FE3 | Access token süresi dolmadan yenilenir. Aynı anda **tek** refresh yapılır: rotation yüzünden ikinci paralel refresh reddedilir ve oturum düşer (§3). Bir istek yine de 401 alırsa bir kez yenileyip tekrarlanır; olmazsa giriş sayfasına gidilir |
| FE4 | Role göre butonlar `myRole`'e bakılarak gizlenir, ama karar her zaman API'nindir: 403 gelirse mesaj gösterilir |
| FE5 | Todo güncellemesinde `version` gönderilir. Version çakışmasında (409) "başkası değiştirdi" denir ve todo yeniden yüklenir |
| FE6 | `ProblemDetail` okunur: 400'de `errors` ilgili alanın altında, diğer hatalarda `detail` bildirim olarak gösterilir |
| FE7 | API tipleri OpenAPI tanımından (Q2) üretilir, elle yazılmaz; API değişince tipler yeniden üretilir |

### Kararlar

- **Aynı origin.** Canlıda frontend, API ve Keycloak aynı domain'den servis edilir (Caddy: `/` dosyalar, `/api` app,
  `/auth` Keycloak). API için CORS gerekmez, Keycloak'ın token ucu da aynı origin'dedir. Local'de Vite dev server `/api`'yi
  `localhost:8080`'e proxy'ler; Keycloak `localhost:8180`'dedir ve `deeptodo-web` client'ının web origin'lerinde Vite'ın
  adresi listelidir.
- **Refresh token bellekte, BFF yok.** Tarayıcıdaki bir public client'ta refresh token'ı JavaScript tutar; bir XSS açığı
  onu çalabilir. Daha güvenli yol BFF'dir (backend-for-frontend): token'ları sunucu tutar, tarayıcıya yalnız `HttpOnly`
  bir oturum cookie'si gider. BFF ayrı bir sunucu bileşeni ve CSRF koruması ister; v1'de kapsam dışı. Riski azaltan
  ayarlar: kısa access token, refresh rotation, sıkı redirect URI'ler, Content-Security-Policy (Q5).
- **Vite + React + TypeScript, Next.js değil.** SEO yok, bütün veri API'den geliyor; statik dosyalar yeter, sunucu tarafı
  render gereksiz.
- **Aynı repo.** Tek CI, tek release; bir API değişikliği ile onu kullanan ekran aynı commit'e girer.
- **Kütüphaneler** (UI bileşenleri, sunucu state'i, router) F1'in planında seçilir. Öneri: sade tutmak (TanStack Query +
  hazır bir bileşen kütüphanesi).

---

## 13. Redis: rate limit ve üyelik cache'i

> Adımlar: **R1** (Redis altyapısı, API rate limit), **R2** (üyelik cache'i). Karar 2026-11-30: Redis v1'in parçası.

### Nedir

Redis bu projede iki iş yapar ve ikisinde de **kalıcı veri tutmaz**:

1. **Kısa ömürlü sayaçlar:** kullanıcı başına yazma isteklerini sınırlamak (R1).
2. **Türetilmiş bir kopya:** "şu kullanıcı şu workspace'te hangi rolde" bilgisinin cache'i (R2). Kaynağı
   `workspace_members` tablosudur.

Redis'in bütün verisi kaybolsa bile bir kayıt kaybolmaz: sayaçlar sıfırlanır, cache DB'den yeniden dolar. Bu yüzden
Redis yedeklenmez (§11 D9).

### API rate limit (R1)

Login denemelerini Keycloak sınırlar (brute-force koruması, §3). Redis'teki sınır API'nin kendi yazma uçları içindir:
bir kullanıcının (ya da token'ı çalınmış bir hesabın) kısa sürede binlerce todo açmasını engeller. Karar 2026-12-03:
login Keycloak'a geçince R1 login sınırından kullanıcı başına yazma sınırına döndü.

| # | Kural |
|---|---|
| RL1 | Yazma istekleri (POST, PUT, PATCH, DELETE) **kullanıcı başına** sayılır. Eşik ve pencere config'tedir (başlangıç önerisi: dakikada 60). Okuma istekleri sayılmaz |
| RL2 | Sınır aşılınca istek controller'a ulaşmaz; cevap **429** `ProblemDetail` ve kalan süreyi saniye olarak veren `Retry-After` header'ıdır |
| RL3 | Sayaç atomik artar: artırma ve ilk artışta süre koyma tek round-trip'tir (Lua script ya da `MULTI`). Ayrı iki komut arasında süre konmadan kalan sayaç sonsuza kadar yaşar |
| RL4 | Sayaç kimliği doğrulanmış kullanıcının uygulamadaki id'sidir; bu yüzden sınır kimlik doğrulamadan **sonra** çalışır. Token'sız istek zaten 401'dir ve sayılmaz |
| RL5 | Redis'e ulaşılamazsa istek **fail-open** çalışır: sınır uygulanmaz, WARN loglanır. Kesin karar R1'in planında verilir |
| RL6 | Key: `rl:write:<userId>`. Key'de email ya da token yoktur |

Kimlik doğrulamasız uçlara (yalnız health) ve login'e karşı IP bazlı sınır uygulamada yoktur; login'i Keycloak, IP
bazlı genel sınırı gerekirse Caddy korur. `X-Forwarded-For` güven tuzağı yine de Keycloak'ın proxy ayarında (D12) ve
Caddy'nin arkasında doğru istemci IP'sini görmekte geçerlidir; Q5'te konuşulur.

### Üyelik cache'i (R2)

| # | Kural |
|---|---|
| MC1 | `requireMember` / `requireOwner` önce Redis'e bakar (`member:<workspaceId>:<userId>` → rol). Yoksa DB'den okur ve süreli (TTL, başlangıç önerisi 10 dakika) yazar: **cache-aside** |
| MC2 | Yalnız üyeler cache'lenir. "Üye değil" sonucu cache'lenmez; böylece yeni eklenen üye için temizlenmesi gereken bir negatif kayıt olmaz |
| MC3 | Üyeliği değiştiren her işlem (ekleme, rol değişikliği, çıkarma, ayrılma, hesap kapatma) ilgili key'i **transaction commit edildikten sonra** siler. Commit'ten önce silmek yetmez: arada başka bir istek eski DB değerini okuyup cache'e geri yazabilir |
| MC4 | Redis'e ulaşılamazsa üyelik DB'den okunur. Yetki kararı yanlış verilmez, yalnız yavaşlar |
| MC5 | Cache'te yalnız rol durur. Workspace'in arşiv durumu ve kullanıcının hesap durumu cache'lenmez, her zamanki gibi okunur |

#### Bayat yetki: kalan risk

MC3'e rağmen dar bir yarış kalır:

1. A isteği DB'den "Mehmet OWNER" okur.
2. B isteği Mehmet'i MEMBER yapar, commit eder ve key'i siler.
3. A isteği az önce okuduğu "OWNER" değerini cache'e yazar.

Bu durumda Mehmet en fazla TTL kadar eski rolüyle görülür. Bu risk R2'de bilerek gösterilir ve TTL'nin neden kısa
tutulduğunu açıklar. Tamamen kapatmanın yolları (versiyonlu değer, her yazmada DB'yle karşılaştırma) bu projenin
ölçeğinde gerekmez.

### Kural nerede korunur

| Kural | Kod | Redis | DB |
|---|:-:|:-:|:-:|
| İstek sınırı (RL1–RL3) | ✓ kimlik doğrulamadan sonra çalışan filter ya da interceptor, 429'a çevirme | ✓ atomik sayaç ve süre | |
| Login denemesi | Keycloak (brute-force koruması) | | |
| Üyelik kaynağı | ✓ `requireMember` | yalnız kopya | ✓ `workspace_members` |
| Cache temizliği (MC3) | ✓ commit sonrası (`afterCommit` / `@TransactionalEventListener`) | | |

### Kararlar

- **Neden Redis, uygulama içi cache (Caffeine) değil?** Tek instance'ta Caffeine aynı işi yapardı, hatta daha hızlı. Redis
  seçimi bilinçli: birden çok instance'ta paylaşılan sayaç ve paylaşılan cache'in nasıl çalıştığını öğretiyor. Ayrıca
  rate limit'in uygulama yeniden başlayınca sıfırlanmamasını sağlıyor.
- **Rate limit kütüphanesi (Bucket4j gibi) değil, kendi sayacımız.** Sabit pencereli sayaç (`INCR` + `EXPIRE`) birkaç
  satırdır ve atomiklik sorusunu açıkça gösterir. Sabit pencerenin kenar sorunu (pencere sınırında iki kat deneme) bilinir
  ve kabul edilir.
- **Spring Cache (`@Cacheable` / `@CacheEvict`) mı, açık `RedisTemplate` mi?** `@CacheEvict` varsayılan olarak metot
  bittiğinde, commit'ten önce siler (MC3 bozulur); transaction-aware bir cache manager gerekir. Hangisinin seçileceğine R2'nin
  planında karar verilir; iki yolun da tuzağı gösterilir.
- **Token kara listesi yok.** Kapatılan hesap, kullanıcı kaydı her istekte okunduğu için anında 401 alır (§2 U7).
  Logout'tan sonra elde kalan access token en fazla 5 dakika daha geçerlidir; bunun için her isteğe bir Redis çağrısı
  eklemeye değmez.

---

## 14. Kafka: domain olayları ve aktivite akışı

> Adımlar: **K1** (transactional outbox, olayların yayınlanması), **K2** (consumer, aktivite akışı). Karar 2026-11-30: Kafka
> v1'in parçası.

### Nedir

Workspace'te bir şey olduğunda (todo oluşturuldu, atandı, üye çıkarıldı) bir **domain olayı** üretilir ve Kafka'ya
yayınlanır. Bu olayları tüketen consumer, workspace'in **aktivite akışını** ("Ayşe, Mehmet'i 'Literatür' todo'suna
atadı") kurar.

Kafka yalnız **yan etkiler** içindir. Bir domain kuralı (ör. üye çıkarılınca atamaların temizliği, WM6) Kafka'ya
taşınmaz; aynı transaction'da kalır. Taşınsaydı kural "eninde sonunda" doğru olurdu ve arada atanmış ama üye olmayan biri
görünürdü.

### Olaylar

| Olay | Ne zaman | Payload (envelope'a ek) |
|---|---|---|
| `TodoCreated` | todo oluşturulunca | `todoId`, `projectId`, `title` |
| `TodoStatusChanged` | durum değişince | `todoId`, `title`, `from`, `to` |
| `TodoAssigned` / `TodoUnassigned` | atama eklenip kaldırılınca | `todoId`, `title`, `assigneeUserId` |
| `MemberAdded` / `MemberRemoved` | üye eklenince / çıkarılınca ya da ayrılınca | `memberUserId`, `role` |
| `MemberRoleChanged` | rol değişince | `memberUserId`, `from`, `to` |
| `ProjectArchived` / `WorkspaceArchived` | arşivlenince | ilgili id ve ad |

Her olayın ortak zarfı (envelope): `eventId` (UUID v7), `type`, `schemaVersion`, `workspaceId`, `actorUserId`,
`occurredAt`. Gövde JSON'dur. Payload'da parola, token ya da email olmaz; görünen adlar okuma anında kullanıcı
tablosundan gelir.

Liste K1'de birkaç olayla başlar, K2'de tamamlanır.

### Transactional outbox (K1)

| # | Kural |
|---|---|
| OB1 | Olay, domain değişikliğiyle **aynı DB transaction'ında** `outbox_events` tablosuna yazılır. Transaction rollback olursa olay da yoktur; commit olursa olay kaybolmaz |
| OB2 | Kafka'ya gönderim DB transaction'ının içinde yapılmaz (`CLAUDE.md` → "Transaction"). Ayrı bir **relay** (`@Scheduled`) yayınlanmamış satırları sırayla ve küçük gruplar halinde alır (`FOR UPDATE SKIP LOCKED`), Kafka'ya gönderir, `published_at` yazar |
| OB3 | Teslim garantisi **en az bir kez**dir (at-least-once): gönderip `published_at` yazamadan çöken relay aynı olayı yeniden gönderir. Kafka kapalıysa olaylar outbox'ta bekler, broker dönünce gider |
| OB4 | Producer idempotent ve `acks=all`; mesajın key'i `workspaceId`'dir. Aynı workspace'in olayları aynı partition'a gider, dolayısıyla sırası korunur |
| OB5 | Topic `deeptodo.workspace-events`. Yayınlanmış outbox satırları 7 gün sonra silinir |

### Consumer ve aktivite akışı (K2)

| # | Kural |
|---|---|
| CE1 | Consumer idempotenttir: aktivite kaydı ile işlenen `eventId` aynı DB transaction'ında yazılır (`processed_events`, `eventId` tekil). Aynı olay ikinci kez gelirse atlanır |
| CE2 | Geçici hatada (DB'ye bağlanılamadı) geri çekilerek (backoff) birkaç kez yeniden denenir. Kalıcı hatada (çözümlenemeyen mesaj, bilinmeyen tip ya da `schemaVersion`) mesaj dead-letter topic'e (`deeptodo.workspace-events.DLT`) gider ve consumer durmaz |
| CE3 | `GET /api/workspaces/{wid}/activity` sayfalıdır ve yeniden eskiye sıralanır. Workspace'in her üyesine açıktır, üye olmayana 404 (§1) |
| CE4 | Akış **eventual consistent**'tir: bir işlemden hemen sonra kaydı henüz görünmeyebilir. İstemci ve testler bunu bekler |
| CE5 | Aktivite kayıtları değişmez (append-only) ve silinmez. Arşivlenmiş workspace'in akışı okunabilir |

#### Activity (entity)

| Alan | Anlamı | Tip | Zorunlu | Kural |
|---|---|---|:-:|---|
| `id` | Kimlik | UUID | ✓ | v7 |
| `workspaceId` | Workspace | UUID | ✓ | değişmez |
| `eventId` | Kaynak olay | UUID | ✓ | tekil (CE1) |
| `type` | Olay tipi | metin | ✓ | |
| `actorUserId` | İşlemi yapan | UUID | ✓ | |
| `subjectType` / `subjectId` | Etkilenen kayıt | metin / UUID | ✓ | ör. `TODO` + todo id |
| `data` | Olaya özgü ayrıntı | JSON | ✓ | payload'ın gösterilecek kısmı |
| `occurredAt` | Olayın zamanı | Instant | ✓ | olaydan gelir, consumer'ın zamanı değil |

### Kural nerede korunur

| Kural | Kod | Kafka | DB |
|---|:-:|:-:|:-:|
| Olay kaybolmaz (OB1) | ✓ aynı transaction | | ✓ `outbox_events` |
| Workspace içi sıra (OB4) | ✓ key = `workspaceId` | ✓ partition sırası | |
| Tekrar gelen olay (CE1) | ✓ ön kontrol | | ✓ `eventId` tekilliği (yarış) |
| Bozuk mesaj consumer'ı durdurmaz (CE2) | ✓ hata handler'ı | ✓ DLT | |
| Akışın workspace sınırı (CE3) | ✓ `requireMember` | | ✓ `workspace_id` ile sorgu |

### Kararlar

- **Outbox, doğrudan publish değil.** "DB'ye yaz, sonra Kafka'ya gönder" iki ayrı sisteme yazmaktır (dual write).
  Arada çökerse ya olay kaybolur ya da olmamış bir değişikliğin olayı gider. Outbox, olayı DB'nin transaction'ına bağlar.
- **Polling relay, CDC (Debezium) değil.** CDC yeni bir servis ve connector ister. Polling birkaç saniyelik gecikmeyle
  aynı garantiyi verir ve kodda okunur.
- **Exactly-once değil, idempotent consumer.** Kafka transaction'ları yalnız Kafka'dan Kafka'ya akışta tam garanti
  verir; burada hedef PostgreSQL. Tekrarı DB'deki `eventId` tekilliği yakalar.
- **Neden Kafka, aynı transaction'da aktivite satırı yazmak değil?** Tek uygulamada en basiti, aktivite kaydını işlemle
  aynı transaction'da yazmaktı. Kafka seçimi bilinçli: olay üretenle tüketeni ayırmayı, teslim garantilerini, sıralamayı
  ve hata yönetimini gerçek bir akışta öğretiyor. Yeni bir tüketici (bildirim, arama indeksi) eklemek de koda dokunmadan
  mümkün oluyor.
- **JSON ve `schemaVersion`, schema registry değil.** Tek üretici ve tek tüketici var; Avro ve registry fazladan servis
  getirirdi. Olayın şekli değişince `schemaVersion` artar, consumer bilmediği sürümü DLT'ye gönderir.
- **Tek broker, KRaft.** ZooKeeper yok; tek makinede replikasyon anlamsız (§11 "Kararlar").
