package com.fixlist.profile;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

public class ProfileValidationTest {

    private static List<FieldDef.Option> options(String... ru) {
        List<FieldDef.Option> list = new ArrayList<>();
        for (int i = 0; i < ru.length; i++) list.add(new FieldDef.Option("o_" + i, ru[i], ""));
        return list;
    }

    @Test
    public void emptyNameInBothLanguagesIsRejected() {
        assertEquals(ProfileValidation.Problem.LABEL_EMPTY,
                ProfileValidation.checkCustomField("", "", FieldType.TEXT, null));
        assertEquals(ProfileValidation.Problem.LABEL_EMPTY,
                ProfileValidation.checkCustomField("  ", null, FieldType.TEXT, null));
    }

    @Test
    public void nameInOneLanguageIsEnough() {
        assertEquals(ProfileValidation.Problem.NONE,
                ProfileValidation.checkCustomField("Цвет", "", FieldType.TEXT, null));
        assertEquals(ProfileValidation.Problem.NONE,
                ProfileValidation.checkCustomField("", "Color", FieldType.NUMBER, null));
    }

    @Test
    public void choiceNeedsAtLeastOneNonEmptyOption() {
        assertEquals(ProfileValidation.Problem.NO_OPTIONS,
                ProfileValidation.checkCustomField("Цвет", "", FieldType.CHOICE, null));
        assertEquals(ProfileValidation.Problem.NO_OPTIONS,
                ProfileValidation.checkCustomField("Цвет", "", FieldType.CHOICE, options()));
        assertEquals(ProfileValidation.Problem.NO_OPTIONS,
                ProfileValidation.checkCustomField("Цвет", "", FieldType.CHOICE, options("", "  ")));
        assertEquals(ProfileValidation.Problem.NONE,
                ProfileValidation.checkCustomField("Цвет", "", FieldType.CHOICE, options("", "Чёрный")));
    }

    @Test
    public void optionsAreIgnoredForNonChoiceTypes() {
        assertEquals(ProfileValidation.Problem.NONE,
                ProfileValidation.checkCustomField("Вес", "", FieldType.NUMBER, options()));
    }

    @Test
    public void optionWithOnlyEnglishNameCounts() {
        List<FieldDef.Option> list = new ArrayList<>();
        list.add(new FieldDef.Option("o_1", "", "Black"));
        assertEquals(1, ProfileValidation.countNonEmpty(list));
    }
}
