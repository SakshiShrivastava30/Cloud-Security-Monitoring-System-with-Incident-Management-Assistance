
import {
  ResponsiveContainer,
  PieChart,
  Pie,
  Cell,
  Tooltip,
  Legend,
} from "recharts";

const COLORS = {
  Critical: "#ef4444",
  High: "#f97316",
  Medium: "#eab308",
  Low: "#22c55e",
};

function AssetRiskChart({ assets = [] }) {
  const riskData = [
    { name: "Critical", value: 0 },
    { name: "High", value: 0 },
    { name: "Medium", value: 0 },
    { name: "Low", value: 0 },
  ];

  assets.forEach((asset) => {
    const score = Number(asset.riskScore) || 0;

    if (score >= 85) {
      riskData[0].value++;
    } else if (score >= 70) {
      riskData[1].value++;
    } else if (score >= 40) {
      riskData[2].value++;
    } else {
      riskData[3].value++;
    }
  });

  const totalAssets = assets.length;

  return (
    <section className="asset-risk-chart-section">
      <div className="asset-chart-header">
        <div>
          <h3>Asset Risk Distribution</h3>
          <p>Breakdown of assets based on their risk scores</p>
        </div>

        <span className="asset-chart-total">
          {totalAssets} Assets
        </span>
      </div>

      {totalAssets === 0 ? (
        <div className="asset-chart-empty">
          No asset data available
        </div>
      ) : (
        <div className="asset-chart-content">
          <div className="asset-chart-visual">
            <ResponsiveContainer width="100%" height={260}>
              <PieChart>
                <Pie
                  data={riskData.filter((item) => item.value > 0)}
                  dataKey="value"
                  nameKey="name"
                  cx="50%"
                  cy="50%"
                  innerRadius={65}
                  outerRadius={95}
                  paddingAngle={3}
                >
                  {riskData
                    .filter((item) => item.value > 0)
                    .map((entry) => (
                      <Cell
                        key={entry.name}
                        fill={COLORS[entry.name]}
                      />
                    ))}
                </Pie>

                <Tooltip />
                <Legend verticalAlign="bottom" />
              </PieChart>
            </ResponsiveContainer>
          </div>

          <div className="asset-risk-legend">
            {riskData.map((item) => (
              <div
                className="asset-risk-legend-item"
                key={item.name}
              >
                <div className="asset-risk-legend-label">
                  <span
                    className="asset-risk-dot"
                    style={{
                      backgroundColor: COLORS[item.name],
                    }}
                  />
                  <span>{item.name} Risk</span>
                </div>

                <strong>{item.value}</strong>
              </div>
            ))}
          </div>
        </div>
      )}
    </section>
  );
}

export default AssetRiskChart;
