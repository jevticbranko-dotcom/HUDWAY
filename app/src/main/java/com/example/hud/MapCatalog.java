package com.example.hud;

/**
 * Spisak mapa koje korisnik moze da preuzme.
 * Format je Mapsforge (.map), napravljen od OpenStreetMap podataka.
 *
 * Imena fajlova prate nazive na Mapsforge serveru. Ako neka zemlja javi gresku
 * "HTTP 404", otvorite u pregledacu
 * http://ftp-stud.hs-esslingen.de/pub/Mirrors/download.mapsforge.org/maps/v5/europe/
 * i ispravite putanju ispod.
 */
final class MapCatalog {

    private MapCatalog() {
    }

    static final class Country {
        final String name;   // naziv koji se prikazuje
        final String path;   // putanja na serveru, u odnosu na BASES

        Country(String name, String path) {
            this.name = name;
            this.path = path;
        }

        String fileName() {
            return path.substring(path.lastIndexOf('/') + 1);
        }
    }

    /**
     * Serveri, redom kojim se pokusavaju.
     * Prvi je obican HTTP jer Android 4 cesto ne uspeva da otvori novije HTTPS veze;
     * novije verzije Androida HTTP blokiraju i same prelaze na drugi (HTTPS) server.
     */
    static final String[] BASES = {
            "http://ftp-stud.hs-esslingen.de/pub/Mirrors/download.mapsforge.org/maps/v5/",
            "https://download.mapsforge.org/maps/v5/"
    };

    static final Country[] COUNTRIES = {
            new Country("Srbija", "europe/serbia.map"),
            new Country("Bosna i Hercegovina", "europe/bosnia-herzegovina.map"),
            new Country("Crna Gora", "europe/montenegro.map"),
            new Country("Hrvatska", "europe/croatia.map"),
            new Country("Slovenija", "europe/slovenia.map"),
            new Country("Severna Makedonija", "europe/macedonia.map"),
            new Country("Albanija", "europe/albania.map"),
            new Country("Bugarska", "europe/bulgaria.map"),
            new Country("Rumunija", "europe/romania.map"),
            new Country("Mađarska", "europe/hungary.map"),
            new Country("Grčka", "europe/greece.map"),
            new Country("Austrija", "europe/austria.map")
    };
}
