ASTRA J - SRNUBI T10 DIKEY EKRAN LAUNCHER PROJESI
=================================================

Bu ZIP dosyasi, Srnubi T10 9.7 inc dikey ekranli Opel Astra J multimedya
cihaziniz icin hazirlanmis eksiksiz Kotlin / Jetpack Compose Android Launcher
kaynak kodudur.

APK OLUSTURMANIN 2 YOLU:

YOL 1: BILGISAYARA PROGRAM KURMADAN (GITHUB ACTIONS - EN KOLAY)
1. github.com adresinde ucretsiz hesap acin (veya giris yapin).
2. Yeni bir depo (New Repository) olusturun (orn: astra-j-launcher).
3. Bu ZIP'i bir klasore cikartin ve icindeki tum dosya/klasorleri (gizli .github klasoru dahil)
   GitHub deposuna yukleyin.
4. Yukleme bitince ustteki "Actions" sekmesine tiklayin.
5. "Build Astra J Launcher APK" isleminin yesil tik olmasini bekleyin (~2-3 dakika).
6. Islemin icine girip alttaki "Artifacts" bolumunden "AstraJ-SrnubiT10-Launcher-APK" dosyasini indirin.
7. Indirdiginiz ZIP'in icindeki "app-debug.apk" dosyasini USB bellekle T10'a kurun.

YOL 2: ANDROID STUDIO ILE KENDI BILGISAYARINIZDA
1. developer.android.com/studio adresinden Android Studio'yu kurun.
2. Bu ZIP dosyasini bir klasore cikartin.
3. Android Studio > Open ile cikardiginiz klasoru secin ve Gradle esitlemesinin bitmesini bekleyin.
4. Ust menuden: Build > Build Bundle(s) / APK(s) > Build APK(s) tiklayin.
5. Olusan app-debug.apk dosyasini USB bellege kopyalayin.

SRNUBI T10 CIHAZA KURULUM VE VARSAYILAN YAPMA:
1. app-debug.apk dosyasini USB bellege atin ve T10'un USB girisine takin.
2. T10'da Dosya Yoneticisi'ni acip APK'ya dokunun (Bilinmeyen kaynaklara izin verin) ve yukleyin.
3. Ilk acilista GPS (Konum) iznini onaylayin.
4. Ayarlar > Uygulamalar > Varsayilan Uygulamalar > Ana Ekran Uygulamasi bolumunden
   "Astra J Launcher" secin. (Boylece eski alttaki Bluetooth bari tamamen kalkar.)
5. Klima Barini Eslestirme: Alttaki "A/C" butonuna UZUN BASARAK T10 cihazinizdaki
   dahili Klima / CANBUS uygulamasini bir kez secin; bundan sonra her dokunusta otomatik acilir.
