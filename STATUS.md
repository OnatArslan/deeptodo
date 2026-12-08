# DeepToDo — Status

> [SPEC.md](SPEC.md) hedefi, bu dosya repository'nin şu anki gerçek durumunu gösterir. Her adımın review'ı bitince güncellenir.

## Last updated

2026-12-03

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
O1 kalktı. Spring Security kursu Keycloak'a göre baştan yazıldı (12 başlık, spring-tutor'da; ROADMAP'teki S, M1 ve Q1
satırları yeni numaralarla).

**Çalışma biçimi (karar 2026-11-23, kilitli): kodu Claude yazar, Onat aktif review ile öğrenir;** dört çekirdek parçayı
(C2, W2, S1, S4) Onat yazar. Ayrıntı `CLAUDE.md` → "Roller".

## Active task

Spec v11 (v10'a ek olarak kimlik baştan Keycloak'ta), ROADMAP, CLAUDE.md, README ve STATUS'taki değişiklikler commit
edilmedi; Onat'ın review'ı bekleniyor. Yeni Spring Security kursu spring-tutor'a yüklendi (2026-12-03). **Onat "başla" diyene kadar hiçbir adıma başlanmaz;** sonra
**C1** planı.

Sıra: Spring Core → Web → Data JPA → Security (Keycloak) → Üyelik → Redis → Kafka → Test / paket / canlı → Frontend
(ROADMAP C → W → J → S → M → R → K → Q → F).

## Completed steps

_Yok._

## Local environment

- PostgreSQL (`compose.yaml`) host'ta `127.0.0.1:5433` → container 5432. Host 5432 bu makinede başka bir projede (`library-postgres`).
- **Dikkat:** local DB volume'ünde önceki sürümden bir `users` tablosu ve `flyway_schema_history` duruyor. İlk migration'dan
  (J1) önce volume sıfırlanmalı (`docker compose down -v && docker compose up -d`), yoksa Flyway eski V1'in checksum'ıyla çakışır.
- `secrets/` (gitignore) içinde önceki sürümden 2048-bit JWT key çifti var. Keycloak kararıyla (2026-12-03) gereksiz
  kaldı; silmek Onat'ın kararı. S2'de Keycloak'ın admin parolası ve client secret'ları buraya girer (Onat).
- Local Keycloak S2'de gelir: host `127.0.0.1:8180` (8080 uygulamanın).

## Applied migrations

_Yok._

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
