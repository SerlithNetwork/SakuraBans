package net.serlith.sakurabans.api.template;

import net.serlith.sakurabans.api.model.Lengths;
import net.serlith.sakurabans.api.model.PunishmentType;
import net.serlith.sakurabans.api.validation.FieldError.Code;
import net.serlith.sakurabans.api.validation.Validator;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * One step of a {@link LadderTemplate}: a punishment of its own type, or none (only actions).
 */
public interface TemplateStep {

    /** The most actions a step or a template may have. */
    int MAX_ACTIONS = 16;

    /** The longest action. */
    int MAX_ACTION_LENGTH = 255;

    /** The longest message, as for message overrides. */
    int MAX_MESSAGE_LENGTH = 4096;

    /**
     * What this step results in ({@code warn}, {@code kick}, {@code mute 1h}, {@code ban 7d},
     * {@code ipban 7d}). A ladder may mix types: each step decides for itself whether it
     * punishes the account or its address (see {@link TemplateType#address()}); the use counts
     * for the victim the ladder was applied to either way.
     *
     * @return the type, or empty when the step punishes nothing and only runs its actions
     */
    Optional<TemplateType> type();

    /**
     * How long the punishment at this step lasts. Open means the type's default (a warning's
     * {@code warnings.expire-after}); a kick and a step without a punishment are always open, a
     * ban or a mute never.
     *
     * @return the duration
     */
    TemplateDuration duration();

    /**
     * The reason of the punishment at this step, instead of the template's
     * {@link TemplateInfo#reason()}. A reason given with the command wins over both.
     *
     * @return the reason, plain text, or empty for the template's
     */
    Optional<String> reason();

    /**
     * What the player punished at this step is shown instead of the template's
     * {@link TemplateInfo#message()} and the network's message for the type: MiniMessage, with
     * the placeholders of the network's message.
     *
     * @return the message, or empty to use the template's; always empty without a punishment
     */
    Optional<String> message();

    /**
     * What players are told of the punishment at this step instead of the template's
     * {@link TemplateInfo#broadcast()} and the network's public line for the type: MiniMessage,
     * with the placeholders of that line. A blank text tells them nothing.
     *
     * @return the text, or empty to use the template's; always empty without a punishment
     */
    Optional<String> broadcast();

    /**
     * Whether the punishment at this step is silent, instead of the template's
     * {@link TemplateInfo#silent()}. A flag on the command wins over both.
     *
     * @return {@code true} for silent, {@code false} for public, or empty for the template's;
     *         always empty without a punishment
     */
    Optional<Boolean> silent();

    /**
     * Console commands run when this step is applied, after the template's own actions, with
     * the same placeholders (see {@link TemplateInfo#actions()}). A step without a punishment
     * has at least one; there {@code {id}} and {@code {duration}} are empty.
     *
     * @return the commands, without a leading slash, possibly empty
     */
    List<String> actions();

    /**
     * Creates a step.
     *
     * @param type what the step results in, or {@code null} for no punishment
     * @param duration how long it lasts, see {@link #duration()}
     * @param reason the step's reason, or {@code null} for the template's
     * @param message what the punished player is shown, see {@link #message()}, or
     *        {@code null}
     * @param actions console commands to run, see {@link #actions()}; a leading slash is removed
     * @return the step
     * @throws net.serlith.sakurabans.api.validation.ValidationException as {@link Builder#build()}
     */
    static TemplateStep of(final @Nullable TemplateType type, final TemplateDuration duration,
            final @Nullable String reason, final @Nullable String message,
            final List<String> actions) {
        return builder(type, duration).reason(reason).message(message).actions(actions).build();
    }

    /**
     * Creates a step of a type, with the template's reason and message and no actions.
     *
     * @param type what the step results in
     * @param duration how long it lasts, see {@link #duration()}
     * @return the step
     * @throws net.serlith.sakurabans.api.validation.ValidationException if the duration doesn't
     *         suit the type
     */
    static TemplateStep of(final TemplateType type, final TemplateDuration duration) {
        return of(Objects.requireNonNull(type, "type"), duration, null, null, List.of());
    }

    /**
     * Creates a step without a punishment.
     *
     * @param actions console commands to run, at least one
     * @return the step
     * @throws net.serlith.sakurabans.api.validation.ValidationException if there is no action or
     *         one is invalid
     */
    static TemplateStep none(final List<String> actions) {
        return of(null, TemplateDuration.open(), null, null, actions);
    }

    /**
     * Starts a step, for the fields {@link #of} has no parameter for.
     *
     * @param type what the step results in, or {@code null} for no punishment
     * @param duration how long it lasts, see {@link #duration()}
     * @return a builder
     */
    static Builder builder(final @Nullable TemplateType type, final TemplateDuration duration) {
        return new Builder(type, duration);
    }

    /**
     * Checks a message: not blank and at most {@value #MAX_MESSAGE_LENGTH} characters.
     *
     * @param errors where to record the problems
     * @param path the path of the message
     * @param message the message, or {@code null} for none
     * @return {@code errors}
     */
    static Validator validateMessage(final Validator errors, final String path,
            final @Nullable String message) {
        return errors.check(message == null || !message.isBlank(), path, Code.BLANK,
                        "must not be blank")
                .check(message == null || message.length() <= MAX_MESSAGE_LENGTH, path,
                        Code.TOO_LONG, "is longer than " + MAX_MESSAGE_LENGTH + " characters");
    }

    /**
     * Checks a list of actions: at most {@value #MAX_ACTIONS}, each one line, not blank and at
     * most {@value #MAX_ACTION_LENGTH} characters long.
     *
     * @param errors where to record the problems
     * @param path the path of the list
     * @param actions the actions
     * @return {@code errors}
     */
    static Validator validateActions(final Validator errors, final String path,
            final List<String> actions) {
        Objects.requireNonNull(actions, path);
        errors.check(actions.size() <= MAX_ACTIONS, path, Code.OUT_OF_RANGE,
                "has more than " + MAX_ACTIONS + " actions");
        for (int i = 0; i < actions.size(); i++) {
            final String action = Objects.requireNonNull(actions.get(i), path);
            final String command = strip(action);
            errors.check(!command.isEmpty(), path + "[" + i + "]", Code.BLANK,
                            "must not be blank")
                    .check(command.length() <= MAX_ACTION_LENGTH, path + "[" + i + "]",
                            Code.TOO_LONG, "is longer than " + MAX_ACTION_LENGTH + " characters")
                    .check(command.lines().count() <= 1, path + "[" + i + "]",
                            Code.INVALID_FORMAT, "must be one line");
        }
        return errors;
    }

    /**
     * Strips each action and removes a leading slash.
     *
     * @param actions valid actions
     * @return the normalized, immutable list
     */
    static List<String> normalizeActions(final List<String> actions) {
        return actions.stream().map(TemplateStep::strip).toList();
    }

    private static String strip(final String action) {
        final String stripped = action.strip();
        return stripped.startsWith("/") ? stripped.substring(1).strip() : stripped;
    }

    /**
     * Checks a broadcast text: at most {@value #MAX_MESSAGE_LENGTH} characters. It may be
     * blank, which means that players are told nothing.
     *
     * @param errors where to record the problems
     * @param path the path of the text
     * @param broadcast the text, or {@code null} for none
     * @return {@code errors}
     */
    static Validator validateBroadcast(final Validator errors, final String path,
            final @Nullable String broadcast) {
        return errors.check(broadcast == null || broadcast.length() <= MAX_MESSAGE_LENGTH, path,
                Code.TOO_LONG, "is longer than " + MAX_MESSAGE_LENGTH + " characters");
    }

    /** Builds a {@link TemplateStep}. */
    final class Builder {

        private final @Nullable TemplateType type;
        private final TemplateDuration duration;
        private @Nullable String reason;
        private @Nullable String message;
        private @Nullable String broadcast;
        private @Nullable Boolean silent;
        private List<String> actions = List.of();

        private Builder(final @Nullable TemplateType type, final TemplateDuration duration) {
            this.type = type;
            this.duration = Objects.requireNonNull(duration, "duration");
        }

        /**
         * Sets the step's reason.
         *
         * @param reason the reason, or {@code null} for the template's
         * @return this builder
         */
        public Builder reason(final @Nullable String reason) {
            this.reason = reason;
            return this;
        }

        /**
         * Sets what the punished player is shown, see {@link TemplateStep#message()}.
         *
         * @param message the message, or {@code null} for the template's
         * @return this builder
         */
        public Builder message(final @Nullable String message) {
            this.message = message;
            return this;
        }

        /**
         * Sets what players are told, see {@link TemplateStep#broadcast()}.
         *
         * @param broadcast the text, or {@code null} for the template's
         * @return this builder
         */
        public Builder broadcast(final @Nullable String broadcast) {
            this.broadcast = broadcast;
            return this;
        }

        /**
         * Sets whether the step's punishment is silent, see {@link TemplateStep#silent()}.
         *
         * @param silent {@code true} or {@code false}, or {@code null} for the template's
         * @return this builder
         */
        public Builder silent(final @Nullable Boolean silent) {
            this.silent = silent;
            return this;
        }

        /**
         * Sets the console commands to run, see {@link TemplateStep#actions()}.
         *
         * @param actions the commands; a leading slash is removed
         * @return this builder
         */
        public Builder actions(final List<String> actions) {
            this.actions = List.copyOf(Objects.requireNonNull(actions, "actions"));
            return this;
        }

        /**
         * Creates the step.
         *
         * @return the step
         * @throws net.serlith.sakurabans.api.validation.ValidationException if the duration
         *         doesn't suit the type, the reason is blank or too long, an action is invalid
         *         (see {@link #validateActions}), the message is blank, the message or the
         *         broadcast is longer than {@value #MAX_MESSAGE_LENGTH} characters, or a step
         *         without a punishment has a message, a broadcast, a silent setting or no
         *         action
         */
        public TemplateStep build() {
            record Impl(Optional<TemplateType> type, TemplateDuration duration,
                    Optional<String> reason, Optional<String> message,
                    Optional<String> broadcast, Optional<Boolean> silent, List<String> actions)
                    implements TemplateStep {
            }

            final boolean open = this.duration instanceof TemplateDuration.Open;
            final PunishmentType punishment = this.type == null ? null : this.type.punishment();
            final Validator errors = Validator.create()
                    .check(open || punishment != null && !punishment.instant(), "duration",
                            Code.NOT_ALLOWED,
                            this.type == null ? "a step without a punishment has no duration"
                                    : "a kick has no duration")
                    .check(!open || punishment == null || punishment.instant()
                                    || punishment == PunishmentType.WARN,
                            "duration", Code.NOT_ALLOWED,
                            "a ban or mute step needs a duration or permanent")
                    .check(this.type != null || this.message == null, "message",
                            Code.NOT_ALLOWED, "a step without a punishment has no message")
                    .check(this.type != null || this.broadcast == null, "broadcast",
                            Code.NOT_ALLOWED, "a step without a punishment has no broadcast")
                    .check(this.type != null || this.silent == null, "silent",
                            Code.NOT_ALLOWED, "a step without a punishment is not announced")
                    .check(this.type != null || !this.actions.isEmpty(), "actions",
                            Code.NOT_ALLOWED, "a step without a punishment needs an action")
                    .name("reason", this.reason, Lengths.MAX_REASON);
            validateMessage(errors, "message", this.message);
            validateBroadcast(errors, "broadcast", this.broadcast);
            validateActions(errors, "actions", this.actions);
            errors.throwIfAny();
            return new Impl(Optional.ofNullable(this.type), this.duration,
                    Optional.ofNullable(this.reason).map(String::strip),
                    Optional.ofNullable(this.message), Optional.ofNullable(this.broadcast),
                    Optional.ofNullable(this.silent), normalizeActions(this.actions));
        }
    }
}
