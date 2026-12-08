# Az első éles kiadás

1. A meglévő `upload-key.jks` feltöltési kulccsal és az `upload` aliasszal írd alá az 1.7.7-os AAB-t. A kulcsot és a jelszót a saját gépeden tartsd. Az aláíró parancsot a két fájl mappájában futtasd.

   ```powershell
   jarsigner -keystore .\upload-key.jks -signedjar .\Notes_to_PDF_1.7.7_play_signed.aab .\Notes_to_PDF_1.7.7_play_unsigned.aab upload
   jarsigner -verify .\Notes_to_PDF_1.7.7_play_signed.aab
   ```

2. A Play Console éles csatornáján hozz létre kiadást. Töltsd fel az aláírt csomagot, és ellenőrizd az alkalmazásazonosítót (`hu.notesexport.pdf.fixed`), a verziót (1.7.7, kód 15) és a terjesztési országokat. Ha a 15-ös csomagot előbb belső teszten próbáltad ki, az éles kiadáshoz válaszd ki a csomagtárból. Az áttekintés után küldd be felülvizsgálatra.
3. Az áruházi adatlap kapcsolattartási adatai között szerepeljen az alkalmazás [fejlesztői webhelye](https://cubicrush.github.io/Notes-to-PDF-Vector-Export/Notes-to-PDF-Vector-Export/docs/index.html) és az `alogergely@gmail.com` cím. Az adatvédelmi mezőbe az [adatkezelési tájékoztató](https://cubicrush.github.io/Notes-to-PDF-Vector-Export/Notes-to-PDF-Vector-Export/docs/privacy.html) címe kerüljön. A támogatási leveleket és mellékleteiket az ügy lezárása után egy hónappal töröld.
4. A mellékelt [app-ads.txt](app-ads.txt) tartalmát egyeztesd az AdMob személyre szabott sorával. A fájlnak közvetlenül a https://cubicrush.github.io/app-ads.txt címen kell megjelennie. A GitHub Pages felhasználói webhelyhez a `cubicrush.github.io` tároló publikált mappájába töltsd fel. Ha a fájl már más hirdetési rendszerek sorait is tartalmazza, add hozzá az új sort a meglévőkhöz.
5. A Play-adatlap nyilvános megjelenése után az AdMobban nyisd meg a már regisztrált alkalmazást. Az alkalmazásbeállításoknál társítsd a Google Play-adatlapot a csomagnév alapján. A webhely ellenőrzéséhez válaszd a **Verify app → Check for updates** lehetőséget. A teljes hirdetéskiszolgáláshoz az alkalmazásellenőrzés és a jóváhagyás is szükséges.
6. Az AdMob **Privacy & messaging** oldalán ellenőrizd az alkalmazáshoz rendelt európai és érintett amerikai államokra vonatkozó üzenetek közzétételét. A saját telefonodat vedd fel a teszteszközök közé. Ha a fiókodban elérhető a verziószintű tesztmód, az 1.7.7 éles verziónál legyen kikapcsolva.
