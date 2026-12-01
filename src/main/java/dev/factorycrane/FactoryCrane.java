package dev.factorycrane;

import com.simibubi.create.api.contraption.ContraptionType;
import com.simibubi.create.api.registry.CreateRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.extensions.IMenuTypeExtension;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredHolder;

@Mod(FactoryCrane.ID)
public final class FactoryCrane {
    public static final String ID = "factorycrane";
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(ID);
    private static final DeferredRegister<BlockEntityType<?>> ENTITIES =
        DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
        DeferredRegister.create(Registries.CREATIVE_MODE_TAB, ID);
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, ID);
    private static final DeferredRegister<ContraptionType> CONTRAPTIONS = DeferredRegister.create(CreateRegistries.CONTRAPTION_TYPE, ID);
    static final DeferredHolder<ContraptionType, ContraptionType> BRIDGE_TYPE = CONTRAPTIONS.register("bridge",
        () -> new ContraptionType(BridgeContraption::new));
    static final DeferredHolder<ContraptionType, ContraptionType> CARGO_TYPE = CONTRAPTIONS.register("cargo",
        () -> new ContraptionType(CargoContraption::new));
    static final DeferredBlock<BridgeEndBlock> BRIDGE_END = BLOCKS.registerBlock("bridge_end", BridgeEndBlock::new,
        BlockBehaviour.Properties.of().strength(3).noOcclusion());
    public static final DeferredHolder<MenuType<?>, MenuType<CraneMenu>> CRANE_MENU = MENUS.register("crane_controller",
        () -> IMenuTypeExtension.create((id, inventory, data) -> new CraneMenu(id, inventory, data.readBlockPos())));
    public static final DeferredHolder<MenuType<?>, MenuType<FreightContainerMenu>> FREIGHT_MENU = MENUS.register(
        "freight_container", () -> new MenuType<>(FreightContainerMenu::new, FeatureFlags.DEFAULT_FLAGS));

    public static final DeferredBlock<RunwayRailBlock> RAIL = BLOCKS.registerBlock("runway_rail", RunwayRailBlock::new,
        BlockBehaviour.Properties.of().strength(3.0f).noOcclusion());
    public static final DeferredBlock<FreightPalletBlock> PALLET = BLOCKS.registerBlock("freight_pallet", FreightPalletBlock::new,
        BlockBehaviour.Properties.of().strength(2.0f).sound(net.minecraft.world.level.block.SoundType.WOOD).noOcclusion());
    static final DeferredBlock<FreightContainerBlock> SMALL_CONTAINER = BLOCKS.registerBlock("small_freight_container",
        properties -> new FreightContainerBlock(1, 2, properties), freightProperties());
    static final DeferredBlock<FreightContainerBlock> LARGE_CONTAINER = BLOCKS.registerBlock("large_freight_container",
        properties -> new FreightContainerBlock(2, 3, properties), freightProperties());
    static final DeferredBlock<FreightContainerBlock.Oversized> OVERSIZED_CONTAINER = BLOCKS.registerBlock(
        "oversized_freight_container", FreightContainerBlock.Oversized::new, freightProperties());
    public static final DeferredBlock<CraneControllerBlock> CONTROLLER = BLOCKS.registerBlock("crane_controller", CraneControllerBlock::new,
        BlockBehaviour.Properties.of().strength(3.5f).noOcclusion().pushReaction(PushReaction.BLOCK));
    public static final DeferredItem<CraneConsoleItem> CONSOLE = ITEMS.registerItem("crane_console", CraneConsoleItem::new,
        new Item.Properties().stacksTo(1));
    static final DeferredItem<PackedStructureItem> PACKED_STRUCTURE = ITEMS.registerItem("packed_structure", PackedStructureItem::new,
        new Item.Properties().stacksTo(1));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CraneControllerEntity>> CRANE = ENTITIES.register("crane_controller",
        () -> BlockEntityType.Builder.of(CraneControllerEntity::new, CONTROLLER.get()).build(null));
    static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FreightContainerEntity>> FREIGHT_INVENTORY =
        ENTITIES.register("freight_container", () -> BlockEntityType.Builder.of(FreightContainerEntity::new,
            SMALL_CONTAINER.get(), LARGE_CONTAINER.get(), OVERSIZED_CONTAINER.get()).build(null));
    private static final DeferredItem<FreightContainerItem> SMALL_CONTAINER_ITEM = ITEMS.registerItem(
        "small_freight_container", properties -> new FreightContainerItem(SMALL_CONTAINER.get(), properties));
    private static final DeferredItem<FreightContainerItem> LARGE_CONTAINER_ITEM = ITEMS.registerItem(
        "large_freight_container", properties -> new FreightContainerItem(LARGE_CONTAINER.get(), properties));
    private static final DeferredItem<FreightContainerItem> OVERSIZED_CONTAINER_ITEM = ITEMS.registerItem(
        "oversized_freight_container", properties -> new FreightContainerItem(OVERSIZED_CONTAINER.get(), properties));

    private static BlockBehaviour.Properties freightProperties() {
        return BlockBehaviour.Properties.of().strength(3.0f).sound(net.minecraft.world.level.block.SoundType.METAL)
            .pushReaction(PushReaction.BLOCK);
    }

    static {
        ITEMS.registerSimpleBlockItem(RAIL);
        ITEMS.registerSimpleBlockItem(CONTROLLER);
        ITEMS.registerSimpleBlockItem(PALLET);
        TABS.register("factory_crane", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.factorycrane.factory_crane"))
            .icon(() -> new ItemStack(CONSOLE.get()))
            .displayItems((parameters, output) -> {
                output.accept(CONTROLLER.get());
                output.accept(RAIL.get());
                output.accept(CONSOLE.get());
                output.accept(PALLET.get());
                output.accept(SMALL_CONTAINER_ITEM.get());
                output.accept(LARGE_CONTAINER_ITEM.get());
                output.accept(OVERSIZED_CONTAINER_ITEM.get());
            })
            .build());
    }

    public FactoryCrane(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        ENTITIES.register(bus);
        MENUS.register(bus);
        CONTRAPTIONS.register(bus);
        TABS.register(bus);
    }
}
