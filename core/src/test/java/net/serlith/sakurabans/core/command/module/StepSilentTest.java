package net.serlith.sakurabans.core.command.module;

import net.serlith.sakurabans.api.model.Punishment;
import net.serlith.sakurabans.api.model.Visibility;
import net.serlith.sakurabans.api.punish.PunishmentQuery;
import net.serlith.sakurabans.api.template.LadderTemplate;
import net.serlith.sakurabans.api.template.TemplateDuration;
import net.serlith.sakurabans.api.template.TemplateInfo;
import net.serlith.sakurabans.api.template.TemplateStep;
import net.serlith.sakurabans.api.template.TemplateType;
import net.serlith.sakurabans.api.validation.ValidationException;
import net.serlith.sakurabans.core.command.CommandTest;
import net.serlith.sakurabans.core.configuration.TemplateFiles;
import net.serlith.sakurabans.core.model.AdminResult;
import net.serlith.sakurabans.core.model.StoredTemplate;
import net.serlith.sakurabans.core.model.TemplateBuilder;
import org.assertj.core.api.Assertions;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;

/** A ladder step's own {@code silent}: before the template's, after a flag. */
class StepSilentTest extends CommandTest {

    @BeforeEach
    void fixture() {
        this.known(STEVE, "Steve");
    }

    private static TemplateStep warn(final @Nullable Boolean silent) {
        return TemplateStep.builder(TemplateType.WARN, TemplateDuration.open()).silent(silent)
                .build();
    }

    private void ladder(final @Nullable Boolean silent, final TemplateStep... steps) {
        Assertions.assertThat(this.templates.create(TemplateBuilder.ladder("toxicity")
                        .reason("Toxic").silent(silent).steps(List.of(steps)).build(), CONSOLE)
                .join()).isInstanceOf(AdminResult.Ok.class);
    }

    private Visibility lastAnnounced() {
        return this.announced(this.service.query(PunishmentQuery.builder().build()).join()
                .items().stream().max(Comparator.comparingLong(Punishment::id)).orElseThrow());
    }

    @Test
    void stepsDecideBeforeTheirTemplate() {
        this.ladder(true, warn(false), warn(null));

        this.run(this.console, "punish Steve toxicity");
        Assertions.assertThat(this.lastAnnounced()).isEqualTo(Visibility.NORMAL);

        this.run(this.console, "punish Steve toxicity");
        Assertions.assertThat(this.lastAnnounced()).isEqualTo(Visibility.SILENT);
    }

    @Test
    void stepsMaySilenceWhatTheirTemplateLeavesOpen() {
        this.ladder(null, warn(true), warn(null));

        this.run(this.console, "punish Steve toxicity");
        Assertions.assertThat(this.lastAnnounced()).isEqualTo(Visibility.SILENT);

        this.run(this.console, "punish Steve toxicity");
        Assertions.assertThat(this.lastAnnounced()).isEqualTo(Visibility.NORMAL);
    }

    @Test
    void flagsWinOverSteps() {
        this.ladder(null, warn(true));

        this.run(this.console, "punish Steve toxicity -p");

        Assertions.assertThat(this.lastAnnounced()).isEqualTo(Visibility.NORMAL);
    }

    @Test
    void theSettingIsStoredAndWrittenToFiles() {
        this.ladder(null, warn(false), warn(true), warn(null));

        final TemplateInfo stored = this.templateRepository.all().join().stream()
                .map(StoredTemplate::template).findFirst().orElseThrow();
        Assertions.assertThat(((LadderTemplate) stored).steps()).extracting(
                step -> step.silent().orElse(null)).containsExactly(false, true, null);

        final TemplateFiles.Read read = TemplateFiles.definition("toxicity",
                TemplateFiles.tree(stored), "templates.toxicity", null);
        Assertions.assertThat(read.errors()).isEmpty();
        Assertions.assertThat(read.templates()).singleElement().isEqualTo(stored);
    }

    @Test
    void stepsWithoutPunishmentTakeNoSetting() {
        Assertions.assertThatThrownBy(() -> TemplateStep.builder(null, TemplateDuration.open())
                        .actions(List.of("say hi")).silent(true).build())
                .isInstanceOf(ValidationException.class);
    }
}
