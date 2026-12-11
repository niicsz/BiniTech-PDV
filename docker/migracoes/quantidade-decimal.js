const dryRun = process.env.DRY_RUN === "1";
const numeric = ["int", "long", "double"];

function decimalOf(path) {
  return { $round: [{ $toDecimal: path }, 3] };
}

function convertItems(path) {
  return {
    $map: {
      input: path,
      as: "item",
      in: {
        $cond: [
          { $in: [{ $type: "$$item.quantity" }, numeric] },
          { $mergeObjects: ["$$item", { quantity: decimalOf("$$item.quantity") }] },
          "$$item",
        ],
      },
    },
  };
}

function total(collection, pipeline) {
  const result = db
    .getCollection(collection)
    .aggregate([...pipeline, { $group: { _id: null, total: { $sum: "$value" }, count: { $sum: 1 } } }])
    .toArray();
  return result.length === 0
    ? { total: "0", count: 0 }
    : { total: result[0].total.toString(), count: result[0].count };
}

function totals() {
  return {
    estoque: total("products", [{ $project: { value: decimalOf({ $ifNull: ["$stockQuantity", 0] }) } }]),
    vendido: total("sales", [
      { $unwind: "$items" },
      { $project: { value: decimalOf({ $ifNull: ["$items.quantity", 0] }) } },
    ]),
    devolvido: total("sales", [
      { $unwind: "$returns" },
      { $unwind: "$returns.items" },
      { $project: { value: decimalOf({ $ifNull: ["$returns.items.quantity", 0] }) } },
    ]),
    pix: total("pix_charges", [
      { $unwind: "$saleRequest.items" },
      { $project: { value: decimalOf({ $ifNull: ["$saleRequest.items.quantity", 0] }) } },
    ]),
  };
}

function pending() {
  return {
    estoque: db.products.countDocuments({ stockQuantity: { $type: numeric } }),
    vendido: db.sales.countDocuments({ "items.quantity": { $type: numeric } }),
    devolvido: db.sales.countDocuments({ "returns.items.quantity": { $type: numeric } }),
    pix: db.pix_charges.countDocuments({ "saleRequest.items.quantity": { $type: numeric } }),
  };
}

const before = totals();
print("Antes: " + JSON.stringify(before));
print("Documentos com quantidade inteira: " + JSON.stringify(pending()));

if (dryRun) {
  print("DRY_RUN=1: nada foi alterado.");
} else {
  const products = db.products.updateMany({ stockQuantity: { $type: numeric } }, [
    { $set: { stockQuantity: decimalOf("$stockQuantity") } },
  ]);
  const sold = db.sales.updateMany({ "items.quantity": { $type: numeric } }, [
    { $set: { items: convertItems("$items") } },
  ]);
  const returned = db.sales.updateMany({ "returns.items.quantity": { $type: numeric } }, [
    {
      $set: {
        returns: {
          $map: {
            input: "$returns",
            as: "ret",
            in: { $mergeObjects: ["$$ret", { items: convertItems("$$ret.items") }] },
          },
        },
      },
    },
  ]);
  const pix = db.pix_charges.updateMany({ "saleRequest.items.quantity": { $type: numeric } }, [
    { $set: { "saleRequest.items": convertItems("$saleRequest.items") } },
  ]);
  print(
    "Alterados: " +
      JSON.stringify({
        estoque: products.modifiedCount,
        vendido: sold.modifiedCount,
        devolvido: returned.modifiedCount,
        pix: pix.modifiedCount,
      }),
  );
  const after = totals();
  print("Depois: " + JSON.stringify(after));
  print("Restam com quantidade inteira: " + JSON.stringify(pending()));
  if (JSON.stringify(before) !== JSON.stringify(after)) {
    throw new Error("Os totais mudaram depois da migração. Restaure o backup e confira.");
  }
  print("Totais iguais antes e depois.");
}
