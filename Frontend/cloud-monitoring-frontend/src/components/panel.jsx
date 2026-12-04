
function Panel({
  title,
  action,
  onAction,
  children,
  className = "",
}) {
  return (
    <section
      className={`cm-panel ${className}`}
      style={{
        height: "fit-content",
        minHeight: 0,
        alignSelf: "start",
      }}
    >
      <div className="cm-panel-heading">
        <h3>{title}</h3>

        {action && onAction && (
          <button
            type="button"
            className="cm-text-button"
            onClick={onAction}
          >
            {action} →
          </button>
        )}
      </div>

      <div
        className="cm-panel-content"
        style={{
          height: "auto",
          minHeight: 0,
          flex: "0 1 auto",
        }}
      >
        {children}
      </div>
    </section>
  );
}

export default Panel;
