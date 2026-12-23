package fr.runehollow.smp.staff;

import java.util.UUID;

/** target : null pour un bug. place : "monde;x;y;z". handler : vide tant que personne ne s'en occupe. */
public record Report(long id, UUID author, String authorName, UUID target, String targetName, String text,
                     long at, String place, String handler) {
}
