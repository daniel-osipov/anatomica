package io.github.danielosipov.anatomica.api.body;

import io.github.danielosipov.anatomica.api.runtime.Hotkey;
import io.github.danielosipov.anatomica.api.runtime.AbilityInfo;
import io.github.danielosipov.anatomica.api.runtime.MaturationView;
import io.github.danielosipov.anatomica.api.runtime.ResourceView;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.ApiStatus;

/**
 * Immutable read-only view of an Anatomica body.
 *
 * <p>External mods inspect anatomical state exclusively through this interface rather than
 * accessing internal Data Attachments.
 */
@ApiStatus.NonExtendable
public interface BodyView {

    /**
     * Returns the snapshot of a specific body part, if defined in the body schema or synced appearance.
     *
     * @param partId the body part identifier
     * @return an {@link Optional} containing the {@link PartView}
     */
    Optional<PartView> part(ResourceLocation partId);

    /**
     * Returns an unmodifiable map of all visible or known parts in this view keyed by part ID.
     *
     * @return immutable map of part views
     */
    Map<ResourceLocation, PartView> parts();

    /**
     * Checks whether the given anatomical function is currently provided by active parts or implants. Always {@code false}
     * for appearance-only views.
     *
     * @param functionId the function identifier
     * @return {@code true} if the function is currently active
     */
    boolean hasFunction(ResourceLocation functionId);

    /**
     * Returns an unmodifiable set of all currently active function identifiers.
     *
     * @return immutable set of active functions
     */
    Set<ResourceLocation> functions();

    /**
     * Returns an unmodifiable set of currently active deficit rule identifiers.
     *
     * @return immutable set of active deficit rule IDs
     */
    Set<ResourceLocation> activeDeficits();

    /**
     * Returns the running vital grace timers (Spec 9.7): remaining ticks per lethal deficit rule. The holder dies when
     * one reaches {@code 0}. Remote views always return an empty map.
     *
     * @return an immutable map from deficit rule ID to remaining ticks
     */
    default Map<ResourceLocation, Integer> graceTimers() {
        return Map.of();
    }

    /**
     * Returns an unmodifiable set of body-level persistent marker identifiers.
     *
     * @return immutable set of body marker IDs
     */
    Set<ResourceLocation> markers();

    /**
     * Checks whether the given body-level marker is present on this body.
     *
     * @param markerId the marker identifier
     * @return {@code true} if the marker is present on the body
     */
    default boolean hasMarker(ResourceLocation markerId) {
        Objects.requireNonNull(markerId, "markerId");
        return markers().contains(markerId);
    }

    /**
     * Returns whether the body is completely unmodified (all parts natural with self-origin,
     * no extensions, and no markers).
     *
     * @return {@code true} if unmodified
     */
    default boolean isUnmodified() {
        return isUnmodified(Set.of());
    }

    /**
     * Returns whether the body is unmodified, ignoring the specified body or part marker IDs.
     *
     * @param ignoredMarkers marker IDs to ignore when checking modification state
     * @return {@code true} if unmodified aside from ignored markers
     */
    boolean isUnmodified(Set<ResourceLocation> ignoredMarkers);

    /**
     * Returns whether this view represents a public appearance-only projection (such as a remote
     * player on a client) rather than the complete authoritative body state.
     *
     * @return {@code true} if only public visible appearance data is included
     */
    boolean isAppearanceOnly();

    /**
     * Returns whether the body is drawn with the muscle texture because {@link Functions#INTEGUMENT} is missing
     * (Spec 11.7). Also filled for appearance-only views, where an active {@code conceal} block can hide it.
     *
     * @return {@code true} if the body shows muscle instead of skin
     */
    default boolean isSkinless() {
        return false;
    }

    /**
     * Returns whether an implant covers this half of the owner's sight ({@code anatomica:cover_sight}, Spec 9.10). A
     * cover is not a deficit: the body keeps the function, and {@link #hasFunction} does not tell. Always {@code false}
     * for appearance-only views.
     *
     * @param sight {@link Functions#LEFT_SIGHT} or {@link Functions#RIGHT_SIGHT}
     * @return {@code true} if that half is covered; {@code false} for any other function
     */
    default boolean isSightCovered(ResourceLocation sight) {
        return false;
    }

    /**
     * Returns whether the owner sees nothing, because each half of the sight is covered or lost to a deficit (Spec 9.10).
     * This describes the body alone, whatever the game mode. Always {@code false} for appearance-only views.
     *
     * @return {@code true} if the body is blind
     */
    default boolean isBlind() {
        return false;
    }

    /**
     * Returns the active implants with a {@code visual} block, in install order. Unlike {@link #implants()} this is
     * also filled for appearance-only views, so client renderers can use it for every player and corpse.
     *
     * @return immutable list of visible implants
     */
    List<VisibleImplant> visibleImplants();

    /**
     * Returns all installed implant instances, including ones whose definition is no longer loaded.
     * Empty for appearance-only views.
     *
     * @return immutable list of implant instances
     */
    List<ImplantInstance> implants();

    /**
     * Looks up an installed implant instance by Instance ID. Always empty for appearance-only views, like
     * {@link #implants()}; {@link #visibleImplants()} is what a client knows about others.
     *
     * @param instanceId the Instance ID
     * @return the instance, if installed
     */
    default Optional<ImplantInstance> implant(UUID instanceId) {
        Objects.requireNonNull(instanceId, "instanceId");
        return implants().stream().filter(i -> i.instanceId().equals(instanceId)).findFirst();
    }

    /**
     * Looks up the implant instance at a slot address. Always empty for appearance-only views, like {@link #implants()};
     * {@link #visibleImplants()} is what a client knows about others.
     *
     * @param address the slot address
     * @return the instance at that address, if any
     */
    default Optional<ImplantInstance> implantAt(SlotAddress address) {
        Objects.requireNonNull(address, "address");
        return implants().stream().filter(i -> i.address().equals(address)).findFirst();
    }

    /**
     * Returns whether something can be put at {@code address} without taking anything out first: the part is missing,
     * or the slot exists and nothing occupies it. Conditions and resources are up to procedure validation.
     *
     * @param address the slot address
     * @return {@code true} if the place is free; {@code false} if it is taken, does not exist, or this view does not
     *         know it
     */
    default boolean isFree(SlotAddress address) {
        Objects.requireNonNull(address, "address");
        if (address instanceof SlotAddress.PartTarget target) {
            return part(target.partId()).filter(PartView::isMissing).isPresent();
        }
        SlotInfo slot = slots().get(address);
        return slot != null && slot.isFree();
    }

    /**
     * Counts attached implant instances whose definition carries {@code tag}
     * (for example the number of {@code mechanical} implants). Disabled instances count: they are still in the body.
     * Always {@code 0} for appearance-only views.
     *
     * @param tag the tag identifier
     * @return the number of matching attached instances
     */
    default long countImplantsWithTag(ResourceLocation tag) {
        Objects.requireNonNull(tag, "tag");
        return implants().stream().filter(i -> i.attached() && i.hasTag(tag)).count();
    }

    /**
     * Returns every defined resource's state on this body. Available on the server and in the owner's own view on
     * the client; empty for appearance-only views.
     *
     * @return immutable map of resource views keyed by resource ID
     */
    default Map<ResourceLocation, ResourceView> resources() {
        return Map.of();
    }

    /**
     * Returns one resource's state on this body.
     *
     * @param resourceId the resource ID
     * @return the resource view, if the resource is defined and this view carries resources
     */
    default Optional<ResourceView> resource(ResourceLocation resourceId) {
        Objects.requireNonNull(resourceId, "resourceId");
        return Optional.ofNullable(resources().get(resourceId));
    }

    /**
     * Returns the maturation counters of an installed instance. Only available on the server.
     *
     * @param instanceId the Instance ID
     * @return immutable map of counters keyed by counter ID; empty if none or unknown
     */
    default Map<String, MaturationView> maturation(UUID instanceId) {
        return Map.of();
    }

    /**
     * Returns the active abilities an installed instance offers, with their cooldowns.
     *
     * @param instanceId the Instance ID
     * @return immutable list of abilities; empty if none or unknown
     */
    default List<AbilityInfo> abilities(UUID instanceId) {
        return List.of();
    }

    /**
     * Returns the hotkeys the holder assigned to abilities and zooms of an implant instance.
     *
     * @param instanceId the Instance ID
     * @return immutable map keyed by ability ID; empty if none, unknown, or not known to this client
     */
    default Map<ResourceLocation, Hotkey> hotkeys(UUID instanceId) {
        return Map.of();
    }

    /**
     * Returns the {@code world_time} of the body's last procedure.
     *
     * @return the time, or {@code 0} if the body never had one
     */
    default long lastProcedureWorldTime() {
        return 0L;
    }

    /**
     * Returns the holder's {@code play_time} at the body's last procedure.
     *
     * @return the time, or {@code 0} if the body never had one
     */
    default long lastProcedurePlayTime() {
        return 0L;
    }

    /**
     * Returns all slots that currently exist on the body, keyed by address. Empty for appearance-only views.
     *
     * @return immutable map of slots
     */
    Map<SlotAddress, SlotInfo> slots();
}
