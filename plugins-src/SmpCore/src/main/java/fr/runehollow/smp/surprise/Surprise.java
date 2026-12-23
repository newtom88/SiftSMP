package fr.runehollow.smp.surprise;

/** Un événement du monde. Un seul à la fois. */
interface Surprise {

    /** Nom pour /evenement. */
    String label();

    /** Cherche un lieu et s'annonce. ready(false) si c'est impossible maintenant. */
    void begin(java.util.function.Consumer<Boolean> ready);

    /** Appelé chaque seconde. false quand il est terminé. */
    boolean tick(int second);

    /** Où il se passe, pour ceux qui demandent. */
    String place();

    /** Nettoie tout, aussi à l'arrêt du serveur. */
    void end();
}
