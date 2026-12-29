package dev.exposejae.deathtracker.wcl;

public class CharacterNotFoundException extends RuntimeException {

    public CharacterNotFoundException(String name, String realm, String region) {
        super("Character '%s' was not found on %s-%s".formatted(name, region.toUpperCase(), realm));
    }
}
