# Moje Finance

Android aplikacija za hitro beleženje stroškov in prihodkov. Vsak vnos se sproti zapiše v tvojo tabelo **Moje Finance** na Google Drivu. Aplikacija zna sama prebrati tudi plačila iz obvestil Google Walleta in Revoluta.

**Verzija 1.1 zna:**
- prijavo z Googlom in samodejno ustvarjanje tabele »Moje Finance <leto>« v mapi »Moje Finance« na Drivu;
- vnos odhodka ali prihodka (naslov, vrednost, kategorija, podkategorija, način plačila, datum, projekt, status, komentar);
- branje plačil iz obvestil Google Walleta, Revoluta in NLB Pay. Plačilo pri znanem trgovcu se shrani samo, za neznanega pa aplikacija vpraša po kategoriji in si odgovor zapomni;
- samodejno dodajanje fiksnih mesečnih stroškov in prihodkov, tudi samo za izbrano obdobje (npr. Oktober–Junij);
- urejanje kategorij (s sličicami in podkategorijami), načinov plačila, projektov, fiksnih vnosov in pravil trgovcev kar v aplikaciji;
- delovanje brez povezave: vnosi počakajo na telefonu in se pošljejo, ko je spet internet;
- novo datoteko ob novem letu, v katero prenese kategorije, fiksne stroške, pravila, cilje in projekte;
- zaklepanje s prstnim odtisom ali PIN-om, zaščito pred posnetki zaslona in skrite zneske v obvestilih.

Aplikacija nima svojega strežnika. Podatki gredo neposredno s telefona na Google Drive prijavljenega uporabnika. Dostop ima samo do datotek, ki jih ustvari sama (dovoljenje `drive.file`).

---

## Nastavitev za razvijalca (enkrat)

### 1. Naloži kodo na GitHub

1. Na GitHubu ustvari nov repozitorij, na primer `moje-finance`. Lahko je zaseben.
2. Razširi `MojeFinance.zip` in naloži **vso vsebino** mape (ne mape same) v repozitorij: **Add file → Upload files** → povleci datoteke → **Commit changes**.
   - Pomembno: zraven mora biti tudi skrita mapa `.github` (v njej je navodilo za gradnjo). Na Macu skrite datoteke prikažeš s tipkami **Cmd + Shift + .**, na Windowsih pa v Raziskovalcu pod **Pogled → Skriti elementi**.
   - Če ti nalaganje skrite mape ne gre, v repozitoriju klikni **Add file → Create new file**, vpiši ime `.github/workflows/build.yml` in prilepi vsebino te datoteke.

### 2. Dodaj podpisni ključ kot skrivnost

Ključ dobiš v posebni datoteki (`Podpisni kljuc.zip`). **Nikoli ga ne nalagaj v repozitorij.**

Repozitorij → **Settings → Secrets and variables → Actions → New repository secret**. Dodaj štiri skrivnosti iz datoteke `Skrivnosti za GitHub.txt`:

| Ime | Vrednost |
|---|---|
| `KEYSTORE_BASE64` | celotna vsebina datoteke `KEYSTORE_BASE64.txt` |
| `KEYSTORE_PASSWORD` | geslo iz datoteke |
| `KEY_ALIAS` | `mojefinance` |
| `KEY_PASSWORD` | geslo iz datoteke (isto) |

### 3. Google Cloud: dovoljenje za Drive in Sheets

1. Odpri <https://console.cloud.google.com> in ustvari nov projekt, na primer »Moje Finance«.
2. **APIs & Services → Library**: poišči in vklopi (**Enable**) **Google Drive API** in **Google Sheets API**.
3. **Google Auth Platform** (ali »OAuth consent screen«) → **Get started**:
   - App name: `Moje Finance`, User support email: tvoj e-naslov;
   - Audience: **External**;
   - Contact information: tvoj e-naslov → **Create**.
4. **Data Access → Add or remove scopes**: poišči in označi `.../auth/drive.file` → **Update → Save**.
5. **Audience → Publish app** (stanje »In production«). Ker aplikacija uporablja samo neobčutljivo dovoljenje, Google preverjanje ni potrebno. Če aplikacijo pustiš v načinu »Testing«, se lahko prijavijo samo uporabniki, ki jih dodaš kot testne.
6. **Clients → Create client → Android**:
   - Package name: `si.mojefinance.app`
   - SHA-1 certificate fingerprint: iz datoteke `Skrivnosti za GitHub.txt`
   - **Create**. Kode odjemalca ni treba nikamor vpisovati, ker Google aplikacijo prepozna po imenu paketa in podpisu.

Spremembe v Google Cloud lahko začnejo delovati šele po nekaj minutah.

### 4. Zgradi APK

- Ob vsakem nalaganju v vejo `main` se aplikacija zgradi sama. Ročno: **Actions → Zgradi APK → Run workflow**.
- Ko je gradnja zelena ✓, odpri ta zagon in spodaj pod **Artifacts** prenesi `MojeFinance-apk`. To je zip, v katerem je `MojeFinance.apk`.
- **Za deljenje z drugimi:** **Releases → Draft a new release** → oznaka `v1.0` → **Publish release**. Po nekaj minutah se `MojeFinance.apk` sam pripne k izdaji in ta povezava je tisto, kar deliš.
- Če je gradnja rdeča ✗, odpri zagon, kopiraj zadnjih ~50 vrstic napake in jih pošlji v pogovor.

---

## Namestitev na telefon (za vse uporabnike)

1. Na telefonu prenesi `MojeFinance.apk` in ga odpri. Dovoli nameščanje iz tega vira (brskalnik ali Datoteke).
   Če Play Protect opozori na neznano aplikacijo, izberi **Več podrobnosti → Vseeno namesti**.
2. Odpri aplikacijo → **Prijava z Googlom** → izberi račun → dovoli dostop. Aplikacija na Drivu ustvari mapo »Moje Finance« in tabelo za tekoče leto.
3. **Branje plačil:** zavihek **Razvrsti → Dostop do obvestil** → vklopi »Moje Finance«.
   Če je stikalo sivo (»Omejena nastavitev«): **Podatki o aplikaciji** → meni **⋮** zgoraj desno → **Dovoli omejene nastavitve** → nato znova vklopi dostop do obvestil.
4. **Nastavitve → Izjema za baterijo**, da telefon ne ugasne branja v ozadju (to je pomembno predvsem pri Samsungu in Xiaomiju).
5. Po želji v **Nastavitve → Varnost** vklopi zaklepanje.

Kategorije, načine plačila, projekte in pravila trgovcev urejaš v tabeli (lista **Nastavitve** in **Projekti**). V aplikaciji nato tapni **Osveži**.

---

## Zgradba projekta

```
app/src/main/
  assets/predloga.xlsx            predloga tabele, ki se ob prvi prijavi naloži na Drive
  java/si/mojefinance/
    data/        Store (lokalna shramba), GoogleAuth, GoogleApi (Drive/Sheets REST), Repo (logika)
    notif/       PaymentListener (branje obvestil), PaymentParser, Notifier
    security/    zaklepanje (biometrija, PIN)
    ui/          zasloni (Compose)
.github/workflows/build.yml       gradnja podpisanega APK na GitHubu
```
