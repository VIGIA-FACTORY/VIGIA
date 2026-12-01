package ec.edu.uce.vigia.community.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class EmailTest {

    @ParameterizedTest
    @CsvSource({
        "ana@uce.edu.ec, true",
        "a@b.co, true",
        "ana, false",
        "@uce.edu.ec, false",
        "ana@@uce.edu.ec, false",
        "ana@uce, false",
        "ana@.uce, false",
        "ana@uce., false",
        "'ana p@uce.edu.ec', false"
    })
    void checksTheShapeOfAnEmail(String text, boolean valid) {
        assertThat(Person.isEmail(text)).isEqualTo(valid);
    }
}
