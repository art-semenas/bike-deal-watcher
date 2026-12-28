export function Problem({ onRetry }: { onRetry: () => void }) {
  return (
    <div className="message" role="alert">
      <p>Не удалось получить данные. Проверьте, запущено ли приложение bike-monitor.</p>
      <button onClick={onRetry}>Повторить</button>
    </div>
  )
}
