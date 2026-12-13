# DeepToDo — Status

> [SPEC.md](SPEC.md) hedefi, bu dosya repository'nin şu anki gerçek durumunu gösterir. Her adımın review'ı bitince güncellenir.

## Last updated

2026-12-12

## Current phase

**Sıfırdan, workspace sürümü (spec v9, `SPEC.md`).** Karar (2026-11-26, Onat): proje yeniden sıfırlandı ve workspace'li
sürüme dönüldü: Workspace → Project → Todo, üyelik + OWNER / MEMBER rolleri, workspace düzeyinde tag'ler, todo'ya üye
atama; todo her zaman bir project'te. Commit edilmemiş C1 kodu silindi, C1'den yeniden başlanıyor. Önceki küçük sürüm
(spec v8, kişisel todo) git geçmişinde.

**Kapsam güncellemesi (2026-11-30, Onat):** Redis ve Kafka opsiyonel olmaktan çıktı, v1'in parçası oldu: R1 login rate
limit, R2 üyelik cache'i, K1 transactional outbox, K2 consumer + aktivite akışı (spec v10, §13–§14).

**Kimlik baştan Keycloak'ta (2026-12-03, Onat; spec v11):** API yalnız resource server; register, login, refresh ve logout
Keycloak'ın işi. S bölümü yeniden yazıldı (S1–S6), Onat'ın çekirdek parçası S6 refresh rotation yerine S4 "ilk istekte
kullanıcı açma" oldu. R1 login rate limit yerine kullanıcı başına API rate limit (login'i Keycloak sınırlar). Opsiyonel
O1 kalktı.

**Sıra güncellemesi (2026-12-09, Onat):** bellekte ya da sahte implementasyon yok; Data JPA Web'in önüne alındı
(spec v12). C2 (bellekte `Todo`) kaldırıldı: `Clock` bean'i J1'e, `Todo` ve durum makinesi J4'e geçti. J1 ikiye
bölündü: J1 persistence altyapısı, J2 Workspace; sonraki J adımları birer kaydı. W adımları hazır service'lerin önüne
REST getirir (W1–W4).

**Çalışma biçimi (karar 2026-11-23, kilitli): kodu Claude yazar, Onat aktif review ile öğrenir.** Onat'ın yazacağı
dört çekirdek parça (J4, W2, S1, S4) 2026-12-09'da kaldırıldı; backend'in bütün kodunu Claude yazar. Ayrıntı
`CLAUDE.md` → "Roller".

**Tutor'lardan bağımsız (2026-12-09, Onat):** adımlar kursa bağlı değil; plan "Önce oku" yerine adımın kavramlarını
kendisi anlatır.

## Active task

**J5 yazıldı, review'da (2026-12-12):** commit edilmedi; Onat diff'i okuyor, kontrol soruları bekleniyor. Sonraki
adımın (J6) planı onaylanınca commit edilir. **J4** `03415ef`'de, **J3** `4be03b8`'de, **J2** `0ab7655`'te, **J1**
`403bc00`'da, **C1** `fa95b82`'de commit edildi; kontrol soruları cevaplanınca ROADMAP'te `[x]` olurlar.

C2'nin commit edilmemiş kodu 2026-12-09'da silindi; `Clock` bean'i J1'de, liste sınırları
(`@ConfigurationProperties`) J6'da, onları ilk kullanan sayfalamayla yazılır (karar 2026-12-12; önce J4'teydi).

Sıra: Spring Core → Data JPA → Web → Security (Keycloak) → Üyelik → Redis → Kafka → Test / paket / canlı → Frontend
(ROADMAP C → J → W → S → M → R → K → Q → F).

## Completed steps

_Yok._

## Local environment

- PostgreSQL (`compose.yaml`) host'ta `127.0.0.1:5433` → container 5432. Host 5432 bu makinede başka bir projede (`library-postgres`).
- Local DB volume'ü 2026-12-11'de sıfırlandı (J1); J5'ten sonra içinde `workspaces`, `projects`, `todos`, `tags`, `todo_tags` ve `flyway_schema_history` var.
- Local DB parolası compose'daki atılabilir `deeptodo` (SPEC §10); production'da `SPRING_DATASOURCE_*` env.
- `./mvnw verify` Docker ister (Testcontainers, `postgres:17.6`); bu makinede Docker OrbStack'le açılır.
- `secrets/` (gitignore) içinde önceki sürümden 2048-bit JWT key çifti var. Keycloak kararıyla (2026-12-03) gereksiz
  kaldı; silmek Onat'ın kararı. S2'de Keycloak'ın admin parolası ve client secret'ları buraya girer (Onat).
- Local Keycloak S2'de gelir: host `127.0.0.1:8180` (8080 uygulamanın).

## Applied migrations

- `V1__create_workspaces` (J2, `0ab7655`)
- `V2__create_projects` (J3, `4be03b8`)
- `V3__create_todos` (J4, `03415ef`)
- `V4__create_tags` (J5, local DB'ye 2026-12-12'de uygulandı; henüz commit edilmedi)
- `V5__create_todo_tags` (J5, local DB'ye 2026-12-12'de uygulandı; henüz commit edilmedi)

## Known technical debt

_Yok._

## Locked scope decisions

Uygulama sırasında yeniden açılmaz (değişiklik Onat'ın kararıdır):

- workspace sürümü (karar 2026-11-26): Workspace → Project → Todo; todo her zaman bir project'te
- üyelik + iki rol (OWNER, MEMBER); birden çok OWNER olabilir, son OWNER kuralı; davet akışı yok, OWNER kayıtlı kullanıcıyı ekler
- tag workspace düzeyinde, `TodoTag` açık entity; todo'ya çoklu atama, `TodoAssignee` açık entity (FK üyeliğe)
- üye olmayana 404, üye ama rolü yetmiyorsa 403
- User kapatılır (silinmez); Workspace ve Project arşivlenir; Todo, Tag, üyelik, etiketleme ve atama hard delete
- kimlik baştan Keycloak'ta (karar 2026-12-03; önceki "auth uygulamada, Keycloak yalnız O1" kararının yerine): API
  resource server, kullanıcının uygulamadaki kaydı ilk istekte açılır, Keycloak rolleri kullanılmaz, refresh token
  arayüzün belleğinde (BFF yok)
- Redis v1'in parçası: API rate limit + üyelik cache'i (R1–R2); Kafka v1'in parçası: transactional outbox + aktivite
  akışı (K1–K2). Domain kuralları (ör. üye çıkarılınca atamaların temizliği) Kafka'ya taşınmaz (karar 2026-11-30)
- public HTTPS deploy ve CI v1'in parçası (Q4; karar 2026-11-24)
- deploy GitHub Actions ile (`develop` CI, `main` CD), Oracle Cloud Always Free sunucuda compose + Caddy (Q4–Q6; karar 2026-11-26)
- React frontend v1'in parçası; kodunu Claude yazar, Onat review etmez (F1–F4; karar 2026-11-26)
