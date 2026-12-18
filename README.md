# Pay-Link

## Mock billers and CLI demo

Start the backend, database, RabbitMQ, and all mock billers:

```powershell
docker compose up --build
```

A browser GUI is available after the backend starts at `http://localhost:8000/`. It provides account registration, wallet top-up, bill inquiry/payment, refund status, and payment history.

The Python terminal CLI is also available with `py -3 cli/paylink_cli.py`.

Use the CLI menu to configure billers, register a customer, top up the wallet, pay a bill, and view payment history.

See `mock_servers/README.md` for successful-payment and failed-payment/refund demonstrations.