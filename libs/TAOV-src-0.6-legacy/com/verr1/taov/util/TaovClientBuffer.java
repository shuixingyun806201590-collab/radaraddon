package com.verr1.taov.util;

import com.verr1.controlcraft.foundation.network.executors.ClientBuffer;
import com.verr1.controlcraft.utils.SerializeUtils;
import com.verr1.taov.blocks.harbor_shop.HarborShopOffersV1;
import java.util.List;
import java.util.function.Supplier;

public class TaovClientBuffer {
   public static final Supplier<ClientBuffer<List<HarborShopOffersV1>>> SHOP_OFFER = () -> new ClientBuffer(
         SerializeUtils.ofList(HarborShopOffersV1.SER), List.class
      );
}
