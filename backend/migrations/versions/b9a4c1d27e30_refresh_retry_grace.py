"""refresh retry grace: remember when a refresh token was rotated out

Revision ID: b9a4c1d27e30
Revises: 81562d975d9c
Create Date: 2026-12-01 21:00:00.000000
"""
import sqlalchemy as sa
from alembic import op

revision = 'b9a4c1d27e30'
down_revision = '81562d975d9c'
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.add_column('auth_sessions', sa.Column('prev_refresh_at', sa.DateTime(timezone=True), nullable=True))


def downgrade() -> None:
    op.drop_column('auth_sessions', 'prev_refresh_at')
