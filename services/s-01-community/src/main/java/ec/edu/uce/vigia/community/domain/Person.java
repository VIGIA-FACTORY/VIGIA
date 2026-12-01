package ec.edu.uce.vigia.community.domain;

import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

/** A member of the university community (US-031). The document number is unique among active members. */
public record Person(
        UUID id,
        String documentNumber,
        String firstName,
        String lastName,
        String email,
        MemberType memberType,
        Instant registeredAt) {

    private static final Pattern DOCUMENT = Pattern.compile("[A-Z0-9]{6,20}");

    /** Validates and normalizes the data of a new member. */
    public static Person register(
            UUID id,
            String documentNumber,
            String firstName,
            String lastName,
            String email,
            MemberType memberType,
            Instant now) {
        String document = normalize(documentNumber).toUpperCase(Locale.ROOT);
        if (!DOCUMENT.matcher(document).matches()) {
            throw new DomainException(
                    ErrorCode.INVALID_PERSON, "The document number must have 6 to 20 letters or digits");
        }
        String first = required(firstName, "first name");
        String last = required(lastName, "last name");
        String mail = normalize(email).toLowerCase(Locale.ROOT);
        if (!mail.isEmpty() && !isEmail(mail)) {
            throw new DomainException(ErrorCode.INVALID_PERSON, "The email is not valid");
        }
        if (memberType == null) {
            throw new DomainException(ErrorCode.INVALID_PERSON, "The member type is required");
        }
        return new Person(id, document, first, last, mail.isEmpty() ? null : mail, memberType, now);
    }

    public PersonRegistered registeredEvent() {
        return new PersonRegistered(id, documentNumber, firstName + " " + lastName, memberType, registeredAt);
    }

    /** One {@code @}, no spaces, a local part and a domain with a dot that is neither first nor last. */
    static boolean isEmail(String text) {
        int at = text.indexOf('@');
        if (at <= 0 || at != text.lastIndexOf('@') || text.chars().anyMatch(Character::isWhitespace)) {
            return false;
        }
        String domain = text.substring(at + 1);
        int dot = domain.lastIndexOf('.');
        return dot > 0 && dot < domain.length() - 1 && !domain.startsWith(".");
    }

    private static String required(String value, String field) {
        String text = normalize(value);
        if (text.isEmpty()) {
            throw new DomainException(ErrorCode.INVALID_PERSON, "The " + field + " is required");
        }
        return text;
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
