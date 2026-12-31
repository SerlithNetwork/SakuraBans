package net.serlith.sakurabans.api.punish;

import net.serlith.sakurabans.api.model.Punishment;

import java.time.Duration;
import java.util.Optional;

/**
 * The outcome of {@link PunishmentService#punish(DraftPunishment, PunishOptions)}. Implemented by
 * SakuraBans; don't implement it.
 */
public sealed interface PunishResult permits PunishResult.Success, PunishResult.Failure {

    /**
     * The punishment was created.
     */
    non-sealed interface Success extends PunishResult {

        /**
         * The new punishment.
         *
         * @return the punishment
         */
        Punishment punishment();

        /**
         * The punishment it replaced, when the override policy allowed a replacement.
         *
         * @return the ended punishment, or empty
         */
        Optional<Punishment> superseded();
    }

    /**
     * The punishment was not created.
     */
    non-sealed interface Failure extends PunishResult {

        /**
         * Why it wasn't created.
         *
         * @return the reason
         */
        Reason reason();

        /**
         * The active punishment that blocked it, for {@link Reason#ALREADY_PUNISHED}.
         *
         * @return the existing punishment, or empty
         */
        Optional<Punishment> conflicting();

        /**
         * How long the operator still has to wait, for {@link Reason#COOLDOWN}.
         *
         * @return the remaining cooldown, or empty
         */
        Optional<Duration> retryAfter();

        /**
         * Why a punishment wasn't created.
         */
        enum Reason {

            /** The victim already has one and the override policy kept it. */
            ALREADY_PUNISHED,

            /** The victim is exempt from punishments by this operator. */
            EXEMPT,

            /**
             * A kick of a victim who isn't online on any server of the network: the player, or
             * for an address or a range, anybody with such an address. Nothing was stored.
             */
            NOT_ONLINE,

            /** A {@code PunishmentCreateEvent} listener cancelled it. */
            CANCELLED,

            /** The duration exceeds the operator's limit and reducing it is turned off. */
            LIMIT_EXCEEDED,

            /** The operator is still in a cooldown for this type. */
            COOLDOWN,

            /** No reason was given, and the configuration requires one. */
            REASON_REQUIRED,

            /** No template was given, and the operator's limit group requires one. */
            TEMPLATE_REQUIRED,

            /** No template has this name. */
            UNKNOWN_TEMPLATE,

            /**
             * The template is of another kind: a preset of another type, or a ladder given to
             * {@code punish}, or a preset given to {@code applyLadder}.
             */
            TEMPLATE_TYPE_MISMATCH,

            /**
             * The template's type doesn't fit the victim: a ban or mute preset (or ladder step)
             * that isn't an IP ban or IP mute was given a victim with an address (an address,
             * an account plus address, or a range).
             */
            TEMPLATE_VICTIM_MISMATCH,

            /** The actor isn't allowed to do this (permissions or an integration's guard). */
            FORBIDDEN,

            /**
             * An override policy would end a punishment made from a template with
             * {@code permission-required}, and the actor lacks
             * {@code sakurabans.template.<name>}; nothing was changed.
             */
            TEMPLATE_PROTECTED,

            /**
             * An override policy would end a punishment that is protected from this operator:
             * its issuer is exempt from them, or the console issued it and the configuration
             * protects those; nothing was changed.
             */
            PROTECTED
        }
    }
}
